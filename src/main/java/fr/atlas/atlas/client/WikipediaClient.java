package fr.atlas.atlas.client;

import fr.atlas.atlas.exception.WikipediaUnavailableException;
import fr.atlas.atlas.exception.WikipediaTemporaryException;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.beans.factory.annotation.Autowired;
import fr.atlas.atlas.config.WikipediaProperties;

@Component
public class WikipediaClient {
    private final RestClient restClient;
    private final WikipediaRetryService retryService;

    public WikipediaClient(@Qualifier("wikipediaRestClient") RestClient restClient) {
        this(restClient, new WikipediaRetryService(new WikipediaProperties(), duration -> {}));
    }

    @Autowired
    public WikipediaClient(@Qualifier("wikipediaRestClient") RestClient restClient, WikipediaRetryService retryService) {

        this.restClient = restClient;
        this.retryService = retryService;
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
}
