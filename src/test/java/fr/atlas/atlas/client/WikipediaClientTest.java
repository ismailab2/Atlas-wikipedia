package fr.atlas.atlas.client;

import fr.atlas.atlas.config.WikipediaHttpConfiguration;
import fr.atlas.atlas.config.WikipediaProperties;
import fr.atlas.atlas.exception.WikipediaUnavailableException;

import com.github.tomakehurst.wiremock.WireMockServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

class WikipediaClientTest {

    private static final String BODY = "{\"query\":\"Wikipedia\"}";

    private WikipediaClient wikipediaClient;
    private WireMockServer wireMockServer;

    @BeforeEach
    void setUp() {
        wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
        wireMockServer.start();

        WikipediaProperties properties = new WikipediaProperties();
        properties.setBaseUrl("http://localhost:" + wireMockServer.port());
        properties.setConnectTimeout(Duration.ofSeconds(1));
        properties.setReadTimeout(Duration.ofSeconds(1));
        properties.setUserAgent("Atlas/0.0.1");

        RestClient restClient = new WikipediaHttpConfiguration().wikipediaRestClient(properties);
        wikipediaClient = new WikipediaClient(restClient);
    }

    @AfterEach
    void tearDown() {
        if (wireMockServer != null && wireMockServer.isRunning()) {
            wireMockServer.stop();
        }
    }

    @Test
    void shouldSendUserAgentAndReturnHttpResponse() {
        wireMockServer.stubFor(get(urlEqualTo("/w/api.php?action=query"))
                .willReturn(okJson(BODY)));

        ResponseEntity<String> response = wikipediaClient.get("/w/api.php?action=query");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(BODY, response.getBody());
        wireMockServer.verify(getRequestedFor(urlEqualTo("/w/api.php?action=query"))
                .withHeader("User-Agent", equalTo("Atlas/0.0.1")));
    }

    @Test
    void shouldReturnNotFoundResponseWithoutHidingHttpError() {
        String body = "{\"error\":\"Article not found\"}";
        wireMockServer.stubFor(get(urlEqualTo("/w/api.php?action=missing"))
                .willReturn(aResponse()
                        .withStatus(404)
                        .withHeader("Content-Type", "application/json")
                        .withBody(body)));

        ResponseEntity<String> response = wikipediaClient.get("/w/api.php?action=missing");

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertEquals(body, response.getBody());
        // Une 404 n'est pas une erreur temporaire : pas de nouvelle tentative.
        wireMockServer.verify(1, getRequestedFor(urlEqualTo("/w/api.php?action=missing")));
    }

    @Test
    void shouldThrowWikipediaUnavailableExceptionWhenServerDoesNotRespond() {
        wireMockServer.stop();

        assertThrows(WikipediaUnavailableException.class,
                () -> wikipediaClient.get("/w/api.php?action=query"));
    }

    @Test
    void shouldThrowExceptionWhenReadTimeoutIsExceeded() {
        wireMockServer.stubFor(get(urlEqualTo("/slow"))
                .willReturn(aResponse()
                        .withFixedDelay(500)
                        .withBody("Réponse tardive")));

        WikipediaProperties timeoutProperties = new WikipediaProperties();
        timeoutProperties.setBaseUrl(wireMockServer.baseUrl());
        timeoutProperties.setConnectTimeout(Duration.ofSeconds(3));
        timeoutProperties.setReadTimeout(Duration.ofMillis(100));
        timeoutProperties.setUserAgent("Atlas/0.0.1");

        WikipediaClient timeoutClient =
                new WikipediaClient(new WikipediaHttpConfiguration().wikipediaRestClient(timeoutProperties));

        assertThrows(WikipediaUnavailableException.class, () -> timeoutClient.get("/slow"));
    }

    @Test
    void shouldRetryWhenWikipediaReturns503() {
        wireMockServer.stubFor(get(urlEqualTo("/retry-503"))
                .inScenario("Wikipedia retry")
                .whenScenarioStateIs("Started")
                .willReturn(aResponse().withStatus(503))
                .willSetStateTo("Success"));
        wireMockServer.stubFor(get(urlEqualTo("/retry-503"))
                .inScenario("Wikipedia retry")
                .whenScenarioStateIs("Success")
                .willReturn(okJson(BODY)));

        ResponseEntity<String> response = wikipediaClient.get("/retry-503");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(BODY, response.getBody());
        wireMockServer.verify(2, getRequestedFor(urlEqualTo("/retry-503")));
    }

    @Test
    void shouldRetryWhenWikipediaReturns429() {
        wireMockServer.stubFor(get(urlEqualTo("/retry-429"))
                .inScenario("Wikipedia rate limit")
                .whenScenarioStateIs("Started")
                .willReturn(aResponse().withStatus(429))
                .willSetStateTo("Success"));
        wireMockServer.stubFor(get(urlEqualTo("/retry-429"))
                .inScenario("Wikipedia rate limit")
                .whenScenarioStateIs("Success")
                .willReturn(okJson(BODY)));

        ResponseEntity<String> response = wikipediaClient.get("/retry-429");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(BODY, response.getBody());
        wireMockServer.verify(2, getRequestedFor(urlEqualTo("/retry-429")));
    }

    @Test
    void shouldRetryOnInternalServerError500() {
        wireMockServer.stubFor(get(urlEqualTo("/w/api.php?action=error"))
                .willReturn(serverError()));

        assertThrows(WikipediaUnavailableException.class,
                () -> wikipediaClient.get("/w/api.php?action=error"));

        // 1 essai + 2 nouvelles tentatives (max-retries par défaut).
        wireMockServer.verify(3, getRequestedFor(urlEqualTo("/w/api.php?action=error")));
    }

    @Test
    void shouldRetryAfterTheDelayRequestedByWikipedia() {
        wireMockServer.stubFor(get(urlEqualTo("/retry-after"))
                .inScenario("Retry-After court")
                .whenScenarioStateIs("Started")
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "2"))
                .willSetStateTo("Success"));
        wireMockServer.stubFor(get(urlEqualTo("/retry-after"))
                .inScenario("Retry-After court")
                .whenScenarioStateIs("Success")
                .willReturn(okJson(BODY)));

        assertEquals(BODY, wikipediaClient.get("/retry-after").getBody());
        wireMockServer.verify(2, getRequestedFor(urlEqualTo("/retry-after")));
    }

    @Test
    void shouldGiveUpAtOnceWhenWikipediaAsksToWaitTooLong() {
        wireMockServer.stubFor(get(urlEqualTo("/retry-after-long"))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "3600")));

        assertThrows(WikipediaUnavailableException.class, () -> wikipediaClient.get("/retry-after-long"));
        // Attendre une heure n'a pas de sens pour l'utilisateur : une seule requête, pas de nouvelle tentative.
        wireMockServer.verify(1, getRequestedFor(urlEqualTo("/retry-after-long")));
    }
}