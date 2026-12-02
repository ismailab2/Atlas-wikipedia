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

/** Point d'accès unique à Wikipédia : User-Agent, timeouts et nouvelles tentatives sur 429/5xx. */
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