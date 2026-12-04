
package fr.atlas.atlas.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.client.WikiPage;
import fr.atlas.atlas.dto.SearchResponse;
import fr.atlas.atlas.dto.SearchResult;
import fr.atlas.atlas.exception.ArticleNotFoundException;
import fr.atlas.atlas.exception.WikipediaUnavailableException;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Recherche d'articles : titre exact (avec le cache, via {@link ArticleVerificationService}) et suggestions par
 * préfixe (toujours en direct sur Wikipédia).
 */
@Service
public class WikipediaSearchService implements SearchService {

    private final WikipediaClient wikipediaClient;
    private final ObjectMapper objectMapper;
    private final ArticleVerificationService verificationService;

    public WikipediaSearchService(
            WikipediaClient wikipediaClient,
            ObjectMapper objectMapper,
            ArticleVerificationService verificationService
    ) {
        this.wikipediaClient = wikipediaClient;
        this.objectMapper = objectMapper;
        this.verificationService = verificationService;
    }

    /** {@inheritDoc} Réutilise les articles et redirections en cache via {@link ArticleVerificationService}. */
    @Override
    public SearchResponse search(String query, int limit) {
        try {
            WikiPage article = verificationService.verifyTitle(query);
            return new SearchResponse(List.of(new SearchResult(
                    article.pageId(), article.title(), null, null, article.disambiguation())));
        } catch (ArticleNotFoundException exception) {
            return new SearchResponse(List.of());
        }
    }

    /** {@inheritDoc} */
    @Override
    public SearchResponse suggest(String query, int limit) {
        String uri = "?action=query"
                + "&generator=prefixsearch"
                + "&gpssearch={query}"
                + "&gpslimit={limit}"
                + "&gpsnamespace=0"
                + "&prop=pageprops"
                + "&ppprop=disambiguation"
                + "&redirects=1"
                + "&format=json";
        return fetchResults(uri, limit, query, limit);
    }

    /**
     * Appelle l'API MediaWiki et transforme les pages renvoyées en résultats, dans l'ordre de pertinence de
     * Wikipédia (champ {@code index}).
     *
     * <p>Postconditions : au plus {@code limit} résultats ; les pages inexistantes, invalides ou sans identifiant
     * sont écartées.
     *
     * @throws WikipediaUnavailableException sur une erreur MediaWiki
     * @throws IllegalStateException         sur une réponse 4xx ou illisible : c'est alors un bug de notre côté
     */
    private SearchResponse fetchResults(String uri, int limit, Object... uriVariables) {
        ResponseEntity<String> response = wikipediaClient.get(uri, uriVariables);

        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new IllegalStateException("Erreur HTTP Wikipédia : " + response.getStatusCode());
        }

        try {
            JsonNode root = objectMapper.readTree(response.getBody());

            // MediaWiki peut signaler une erreur même avec HTTP 200.
            JsonNode error = root.path("error");

            if (!error.isMissingNode() && !error.isNull()) {
                String code = error.path("code").asText("unknown");

                throw new WikipediaUnavailableException(
                        new IllegalStateException(
                                "Erreur MediaWiki : " + code
                        )
                );
            }

            JsonNode pages = root.path("query").path("pages");

            List<SearchResult> results = new ArrayList<>();

            if (pages.isObject()) {
                // L'ordre des clés JSON n'est pas le classement des suggestions Wikipédia.
                List<JsonNode> orderedPages = new ArrayList<>();
                pages.forEach(orderedPages::add);
                orderedPages.sort(Comparator.comparingInt(page -> page.path("index").asInt()));

                for (JsonNode article : orderedPages) {

                    // Ignorer les pages inexistantes ou invalides.
                    if (article.has("missing") || article.has("invalid")) {
                        continue;
                    }

                    long pageId = article.path("pageid").asLong(0);

                    // Un pageid doit être strictement positif.
                    if (pageId <= 0) {
                        continue;
                    }

                    String title = article.path("title").asText();

                    if (title.isBlank()) {
                        continue;
                    }

                    boolean disambiguation = article
                            .path("pageprops")
                            .has("disambiguation");

                    results.add(new SearchResult(
                            pageId,
                            title,
                            null,
                            null,
                            disambiguation
                    ));
                }
            }

            return new SearchResponse(
                    results.stream().limit(limit).toList()
            );

        } catch (JsonProcessingException exception) {
            throw new IllegalStateException(
                    "Impossible de lire la réponse de Wikipédia.",
                    exception
            );
        }
    }
}
