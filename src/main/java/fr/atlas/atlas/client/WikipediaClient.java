package fr.atlas.atlas.client;

import fr.atlas.atlas.config.WikipediaProperties;
import fr.atlas.atlas.exception.WikipediaTemporaryException;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Point d'accès unique à Wikipédia : User-Agent, timeouts et nouvelles tentatives sur 429/5xx. Le navigateur ne
 * parle jamais directement à Wikipédia (ADR-02) : tous les appels passent par ici.
 *
 * <p>Le client renvoie les réponses brutes (statut et corps). Il ne lit pas le JSON : chaque service connaît le
 * format de l'API qu'il appelle.
 */
@Component
public class WikipediaClient {

    private final RestClient restClient;
    private final WikipediaRetryService retryService;

    /**
     * Client pour les tests : réglages de nouvelles tentatives par défaut, sans attente réelle entre deux essais.
     *
     * @param restClient client HTTP configuré (URL de base, User-Agent, timeouts)
     */
    public WikipediaClient(@Qualifier("wikipediaRestClient") RestClient restClient) {
        this(restClient, new WikipediaRetryService(new WikipediaProperties(), duration -> {}));
    }

    /**
     * @param restClient   client HTTP configuré (URL de base, User-Agent, timeouts)
     * @param retryService politique de nouvelles tentatives
     */
    @Autowired
    public WikipediaClient(@Qualifier("wikipediaRestClient") RestClient restClient, WikipediaRetryService retryService) {
        this.restClient = restClient;
        this.retryService = retryService;
    }

    /**
     * Requête {@code GET} sans variable d'URI.
     *
     * @see #get(String, Object...)
     */
    public ResponseEntity<String> get(String uri) {
        return get(uri, new Object[0]);
    }

    /**
     * Requête {@code GET} vers Wikipédia.
     *
     * <p>Précondition : {@code uri} contient autant de variables {@code {nom}} que de valeurs dans
     * {@code uriVariables}. Les valeurs sont encodées par Spring : un titre avec espaces ou accents peut être passé
     * tel quel.
     *
     * <p>Postconditions :
     * <ul>
     *   <li>une réponse 2xx, 3xx ou 4xx est renvoyée telle quelle : c'est au service de l'interpréter (un 404 peut
     *   être normal) ;</li>
     *   <li>une réponse 429 ou 5xx n'est jamais renvoyée : la requête est relancée selon
     *   {@link WikipediaRetryService}, puis l'erreur devient une {@link WikipediaUnavailableException}.</li>
     * </ul>
     *
     * @param uri          chemin relatif à l'URL de base, avec ses variables, par exemple
     *                     {@code "?action=query&titles={title}"}
     * @param uriVariables valeurs des variables, dans l'ordre
     * @return la réponse, avec son corps en texte UTF-8
     * @throws WikipediaUnavailableException si Wikipédia ne répond pas (timeout, connexion refusée) ou répond 429/5xx
     *                                       après toutes les tentatives
     */
    public ResponseEntity<String> get(String uri, Object... uriVariables) {
        try {
            return retryService.execute(() ->
                    restClient.get()
                            .uri(uri, uriVariables)
                            .exchange((request, response) -> {
                                int statusCode = response.getStatusCode().value();
                                if (statusCode == 429 || response.getStatusCode().is5xxServerError()) {
                                    String retryAfter = response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER);
                                    throw new WikipediaTemporaryException(statusCode,
                                            RetryAfter.parse(retryAfter, Instant.now()).orElse(null));
                                }
                                String body = StreamUtils.copyToString(response.getBody(), StandardCharsets.UTF_8);
                                return ResponseEntity
                                        .status(response.getStatusCode())
                                        .headers(response.getHeaders())
                                        .body(body);
                            })
            );
        } catch (ResourceAccessException | WikipediaTemporaryException exception) {
            throw new WikipediaUnavailableException(exception);
        }
    }
}