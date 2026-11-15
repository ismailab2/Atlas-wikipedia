
package fr.atlas.atlas.client;

import fr.atlas.atlas.exception.WikipediaUnavailableException;

import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

@Component
public class WikipediaClient {

    private final RestClient restClient;

    public WikipediaClient(@Qualifier("wikipediaRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public ResponseEntity<String> get(String uri) {
        try {
            return restClient.get()
                    .uri(uri)
                    .exchange((request, response) -> {
                        String body = StreamUtils.copyToString(
                                response.getBody(),
                                StandardCharsets.UTF_8
                        );

                        return ResponseEntity
                                .status(response.getStatusCode())
                                .headers(response.getHeaders())
                                .body(body);
                    });

        } catch (ResourceAccessException exception) {
            throw new WikipediaUnavailableException(exception);
        }
    }
}
