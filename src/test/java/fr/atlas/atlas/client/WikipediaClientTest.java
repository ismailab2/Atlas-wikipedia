package  fr.atlas.atlas.client;

import fr.atlas.atlas.config.WikipediaProperties;
import fr.atlas.atlas.config.WikipediaHttpConfiguration;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

import com.github.tomakehurst.wiremock.WireMockServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;


import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

class WikipediaClientTest {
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
        ObjectMapper mapper = JsonMapper.builder()
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .build();
        wikipediaClient = new WikipediaClient(restClient, mapper);
    }

     @AfterEach
     void tearDown() {
         if(wireMockServer != null && wireMockServer.isRunning()) {wireMockServer.stop();}
     }

     @Test
    void shouldSendUserAgentAndReturnHttpResponse() {

        String body = "{\"query\":\"Wikipedia\"}";

        wireMockServer.stubFor(
                get(urlEqualTo("/w/api.php?action=query"))
                        .willReturn(
                                aResponse()
                                        .withStatus(200)
                                        .withHeader("Content-Type", "application/json")
                                        .withBody(body)
                        )
        );

        ResponseEntity<String> response = wikipediaClient.get("/w/api.php?action=query");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(body, response.getBody());

        wireMockServer.verify(
                getRequestedFor(urlEqualTo("/w/api.php?action=query"))
                        .withHeader("User-Agent", equalTo("Atlas/0.0.1"))
        );
    }


    @Test
    void shouldReturnNotFoundResponseWithoutHidingHttpError() {

        String body = "{\"error\":\"Article not found\"}";

        wireMockServer.stubFor(
                get(urlEqualTo("/w/api.php?action=missing"))
                        .willReturn(
                                aResponse()
                                        .withStatus(404)
                                        .withHeader("Content-Type", "application/json")
                                        .withBody(body)
                        )
        );

        ResponseEntity<String> response =
                wikipediaClient.get("/w/api.php?action=missing");

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertEquals(body, response.getBody());
    }

    @Test
    void shouldReturnServerErrorResponseWithoutHidingHttpError() {

        String body = "{\"error\":\"Internal server error\"}";

        wireMockServer.stubFor(
                get(urlEqualTo("/w/api.php?action=error"))
                        .willReturn(
                                aResponse()
                                        .withStatus(500)
                                        .withHeader("Content-Type", "application/json")
                                        .withBody(body)
                        )
        );

        ResponseEntity<String> response =
                wikipediaClient.get("/w/api.php?action=error");

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals(body, response.getBody());
    }

    @Test
    void shouldThrowWikipediaUnavailableExceptionWhenServerDoesNotRespond() {

        wireMockServer.stop();

        assertThrows(
                WikipediaUnavailableException.class,
                () -> wikipediaClient.get("/w/api.php?action=query")
        );
    }

    @Test
    void shouldThrowExceptionWhenReadTimeoutIsExceeded() {

        wireMockServer.stubFor(
                get(urlEqualTo("/slow"))
                        .willReturn(
                                aResponse()
                                        .withFixedDelay(500)
                                        .withBody("Réponse tardive")
                        )
        );

        WikipediaProperties timeoutProperties = new WikipediaProperties();
        timeoutProperties.setBaseUrl(wireMockServer.baseUrl());
        timeoutProperties.setConnectTimeout(Duration.ofSeconds(3));
        timeoutProperties.setReadTimeout(Duration.ofMillis(100));
        timeoutProperties.setUserAgent("Atlas/0.0.1");

        RestClient timeoutRestClient =
                new WikipediaHttpConfiguration()
                        .wikipediaRestClient(timeoutProperties);
        ObjectMapper mapper = JsonMapper.builder()
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .build();
        WikipediaClient timeoutClient =
                new WikipediaClient(timeoutRestClient, mapper);

        assertThrows(
                WikipediaUnavailableException.class,
                () -> timeoutClient.get("/slow")
        );
    }

}