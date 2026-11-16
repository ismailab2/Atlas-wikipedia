
package fr.atlas.atlas.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.dto.SearchResponse;
import fr.atlas.atlas.dto.SearchResult;
import fr.atlas.atlas.exception.WikipediaUnavailableException;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class WikipediaSearchService implements SearchService {

    private final WikipediaClient wikipediaClient;
    private final ObjectMapper objectMapper;

    public WikipediaSearchService(
            WikipediaClient wikipediaClient,
            ObjectMapper objectMapper
    ) {
        this.wikipediaClient = wikipediaClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public SearchResponse search(String query, int limit) {

        String uri = "?action=query"
                + "&titles={query}"
                + "&redirects=1"
                + "&prop=pageprops"
                + "&ppprop=disambiguation"
                + "&format=json";

        ResponseEntity<String> response = wikipediaClient.get(uri, query);

        if (!response.getStatusCode().is2xxSuccessful()) {
            if (response.getStatusCode().is5xxServerError()
                    || response.getStatusCode().value() == 429) {
                throw new WikipediaUnavailableException(
                        new IllegalStateException(
                                "Erreur HTTP Wikipédia : " + response.getStatusCode()
                        )
                );
            }

            throw new IllegalStateException(
                    "Erreur HTTP Wikipédia : " + response.getStatusCode()
            );
        }

        try {
            JsonNode root = objectMapper.readTree(response.getBody());

            JsonNode pages = root.path("query").path("pages");

            List<SearchResult> results = new ArrayList<>();

            if (pages.isObject()) {
                pages.elements().forEachRemaining(article -> {

                    // Une page inexistante est signalée par "missing".
                    if (article.has("missing")) {
                        return;
                    }

                    long pageId = article.path("pageid").asLong();
                    String title = article.path("title").asText();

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
                });
            }

            return new SearchResponse(results.stream()
                .limit(limit)
                .toList()
);

        } catch (JsonProcessingException exception) {
            throw new IllegalStateException(
                    "Impossible de lire la réponse de Wikipédia.",
                    exception
            );
        }
    }
}
