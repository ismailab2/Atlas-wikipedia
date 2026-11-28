package fr.atlas.atlas.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import fr.atlas.atlas.exception.WikipediaUnavailableException;
import fr.atlas.atlas.exception.WikipediaTemporaryException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.beans.factory.annotation.Autowired;
import fr.atlas.atlas.config.WikipediaProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class WikipediaClient {

    private static final String LINKS_URI = "?action=query&format=json&formatversion=2"
            + "&generator=links&gplnamespace=0&gpllimit=max&redirects=1"
            + "&prop=pageprops&ppprop=disambiguation&pageids={id}";
    private static final String PAGE_URI = "?action=query&format=json&formatversion=2"
        + "&redirects=1&prop=pageprops&ppprop=disambiguation&pageids={id}";

    private final RestClient restClient;
    private final WikipediaRetryService retryService;
    private final ObjectMapper objectMapper;

    public WikipediaClient(@Qualifier("wikipediaRestClient") RestClient restClient, ObjectMapper objectMapper) {
        this(restClient, new WikipediaRetryService(new WikipediaProperties(), duration -> {}), objectMapper);
    }

    @Autowired
    public WikipediaClient(@Qualifier("wikipediaRestClient") RestClient restClient, WikipediaRetryService retryService,
                           ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.retryService = retryService;
        this.objectMapper = objectMapper;
    }

    /** Tous les articles cités par un article : suit "continue", ignore les liens rouges, sans doublon. */
    public List<WikiPage> fetchLinks(long pageId) {
        Map<Long, WikiPage> links = new LinkedHashMap<>();   // dédoublonnage par pageid, ordre conservé
        Map<String, String> next = Map.of();                 // bloc "continue" de la page précédente

        do {
            // On renvoie tout le bloc "continue" tel quel, pas seulement gplcontinue.
            StringBuilder uri = new StringBuilder(LINKS_URI);
            List<Object> vars = new ArrayList<>();
            vars.add(pageId);
            for (Map.Entry<String, String> e : next.entrySet()) {
                uri.append('&').append(e.getKey()).append("={c}");
                vars.add(e.getValue());
            }

            ResponseEntity<String> response = checked(get(uri.toString(), vars.toArray()));

            WikiLinksPayload payload = parse(response.getBody());
            if (payload.query() != null && payload.query().pages() != null) {
                for (WikiLinksPayload.Page p : payload.query().pages()) {
                    if(isArticle(p)){
                       links.putIfAbsent(p.pageid(), toWikiPage(p));
                    }
                }
            }
            next = payload.next() == null ? Map.of() : payload.next();
        } while (!next.isEmpty());

        return List.copyOf(links.values());
    }

    private WikiLinksPayload parse(String body) {
        try {
            return objectMapper.readValue(body, WikiLinksPayload.class);
        } catch (JsonProcessingException e) {
            throw new WikipediaUnavailableException(e);      // réponse illisible = Wikipédia en défaut
        }
    }

    public ResponseEntity<String> get(String uri) {
        return get(uri, new Object[0]);
    }

    public ResponseEntity<String> get(String uri, Object... uriVariables) {
        try {
            return retryService.execute(() ->
                    restClient.get()
                            .uri(uri, uriVariables)
                            .exchange((request, response) -> {
                                int statusCode = response.getStatusCode().value();
                                if (statusCode == 429 || response.getStatusCode().is5xxServerError()) {
                                    throw new WikipediaTemporaryException(statusCode);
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

    public Optional<WikiPage> findByPageId(long pageId) {
        WikiLinksPayload payload = parse(checked(get(PAGE_URI, pageId)).getBody());
        if (payload.query() == null || payload.query().pages() == null) {
            return Optional.empty();
        }
        return payload.query().pages().stream()
                .filter(WikipediaClient::isArticle)
                .map(WikipediaClient::toWikiPage)
                .findFirst();
    }

    private ResponseEntity<String> checked(ResponseEntity<String> response) {
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new WikipediaUnavailableException(
                    new IllegalStateException("Wikipédia a répondu " + response.getStatusCode().value()));
        }
        return response;
    }

    private static WikiPage toWikiPage(WikiLinksPayload.Page p) {
        boolean disambiguation = p.pageprops() != null && p.pageprops().containsKey("disambiguation");
        return new WikiPage(p.pageid(), p.title(), disambiguation);
    }

    /** Un vrai article : existe, pas un lien rouge, espace de noms principal. */
    private static boolean isArticle(WikiLinksPayload.Page p) {
        return p.pageid() != null && !Boolean.TRUE.equals(p.missing()) && (p.ns() == null || p.ns() == 0);
    }

    /** Forme du JSON brut (formatversion=2). Interne au client : les autres champs (redirects, limits...) sont ignorés. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record WikiLinksPayload(@JsonProperty("continue") Map<String, String> next, Query query) {
        @JsonIgnoreProperties(ignoreUnknown = true)
        record Query(List<Page> pages) {}
        @JsonIgnoreProperties(ignoreUnknown = true)
        record Page(Long pageid, Integer ns, String title, Boolean missing, Map<String, Object> pageprops) {}
    }
}
