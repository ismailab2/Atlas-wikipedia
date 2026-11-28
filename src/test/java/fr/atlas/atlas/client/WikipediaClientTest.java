package  fr.atlas.atlas.client;

import fr.atlas.atlas.config.WikipediaProperties;
import fr.atlas.atlas.config.WikipediaHttpConfiguration;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;


import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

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
        ObjectMapper mapper = new ObjectMapper();   // comme le bean de JacksonConfiguration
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
        wireMockServer.verify(1, getRequestedFor(urlEqualTo("/w/api.php?action=missing")));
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
        ObjectMapper mapper = new ObjectMapper();   // comme le bean de JacksonConfiguration
        WikipediaClient timeoutClient =
                new WikipediaClient(timeoutRestClient, mapper);

        assertThrows(
                WikipediaUnavailableException.class,
                () -> timeoutClient.get("/slow")
        );
    }

    // ---------------------------------------------------------------------
    // fetchLinks / findByPageId (user story : liens internes exploitables)
    // ---------------------------------------------------------------------

    /** Client dont la base contient /w/api.php, comme en production (les URI des méthodes métier commencent par "?"). */
    private WikipediaClient apiClient() {
        WikipediaProperties properties = new WikipediaProperties();
        properties.setBaseUrl(wireMockServer.baseUrl() + "/w/api.php");
        properties.setConnectTimeout(Duration.ofSeconds(1));
        properties.setReadTimeout(Duration.ofSeconds(1));
        properties.setUserAgent("Atlas/0.0.1");

        ObjectMapper mapper = new ObjectMapper();   // comme le bean de JacksonConfiguration
        return new WikipediaClient(new WikipediaHttpConfiguration().wikipediaRestClient(properties), mapper);
    }

    private static ResponseDefinitionBuilder json(String body) {
        return aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(body);
    }

    @Test
    void fetchLinksShouldKeepArticlesAndDropRedLinksOtherNamespacesAndDuplicates() {

        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php"))
                        .withQueryParam("pageids", equalTo("1"))
                        .withQueryParam("generator", equalTo("links"))
                        .withQueryParam("gplnamespace", equalTo("0"))
                        .willReturn(json("""
                                {"batchcomplete": true, "query": {
                                  "redirects": [{"from": "Tour Eifel", "to": "Tour Eiffel"}],
                                  "pages": [
                                  {"pageid": 10, "ns": 0, "title": "Tour Eiffel"},
                                  {"pageid": 11, "ns": 0, "title": "Paris (homonymie)", "pageprops": {"disambiguation": ""}},
                                  {"ns": 0, "title": "Lien rouge", "missing": true},
                                  {"pageid": 12, "ns": 14, "title": "Catégorie:France"},
                                  {"pageid": 10, "ns": 0, "title": "Tour Eiffel"}
                                ]}}
                                """))
        );

        List<WikiPage> links = apiClient().fetchLinks(1);

        assertEquals(
                List.of(new WikiPage(10, "Tour Eiffel", false),
                        new WikiPage(11, "Paris (homonymie)", true)),
                links
        );
    }

    @Test
    void fetchLinksShouldFollowContinueBlockUntilItDisappears() {

        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php"))
                        .withQueryParam("gplcontinue", absent())
                        .willReturn(json("""
                                {"continue": {"gplcontinue": "0|0|Foo", "continue": "gplcontinue||"},
                                 "query": {"pages": [{"pageid": 10, "ns": 0, "title": "A"}]}}
                                """))
        );
        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php"))
                        .withQueryParam("gplcontinue", equalTo("0|0|Foo"))
                        .withQueryParam("continue", equalTo("gplcontinue||"))
                        .willReturn(json("""
                                {"query": {"pages": [{"pageid": 20, "ns": 0, "title": "B"}]}}
                                """))
        );

        List<WikiPage> links = apiClient().fetchLinks(1);

        assertEquals(List.of("A", "B"), links.stream().map(WikiPage::title).toList());
        wireMockServer.verify(2, getRequestedFor(urlPathEqualTo("/w/api.php")));
    }

    @Test
    void fetchLinksShouldThrowWhenALaterPageFails() {

        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php"))
                        .withQueryParam("gplcontinue", absent())
                        .willReturn(json("""
                                {"continue": {"gplcontinue": "0|0|Foo", "continue": "gplcontinue||"},
                                 "query": {"pages": [{"pageid": 10, "ns": 0, "title": "A"}]}}
                                """))
        );
        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php"))
                        .withQueryParam("gplcontinue", equalTo("0|0|Foo"))
                        .willReturn(aResponse().withStatus(503))
        );

        // Pas de liste partielle : une page en échec fait échouer toute la récupération.
        assertThrows(WikipediaUnavailableException.class, () -> apiClient().fetchLinks(1));
        wireMockServer.verify(1, getRequestedFor(urlPathEqualTo("/w/api.php")).withQueryParam("gplcontinue", absent()));
    }

    @Test
    void fetchLinksShouldReturnEmptyListWhenArticleHasNoLinks() {

        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php")).willReturn(json("{\"batchcomplete\": true}"))
        );

        assertTrue(apiClient().fetchLinks(1).isEmpty());
    }

    @Test
    void fetchLinksShouldThrowWikipediaUnavailableExceptionOnHttpError() {

        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php")).willReturn(aResponse().withStatus(429))
        );

        assertThrows(WikipediaUnavailableException.class, () -> apiClient().fetchLinks(1));
    }

    @Test
    void fetchLinksShouldThrowWikipediaUnavailableExceptionOnUnreadableBody() {

        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php"))
                        .willReturn(aResponse().withStatus(200).withBody("<html>pas du JSON</html>"))
        );

        assertThrows(WikipediaUnavailableException.class, () -> apiClient().fetchLinks(1));
    }

    @Test
    void findByPageIdShouldReturnTheArticle() {

        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php"))
                        .withQueryParam("pageids", equalTo("10"))
                        .willReturn(json("""
                                {"query": {"pages": [{"pageid": 10, "ns": 0, "title": "Tour Eiffel"}]}}
                                """))
        );

        assertEquals(Optional.of(new WikiPage(10, "Tour Eiffel", false)), apiClient().findByPageId(10));
    }

    @Test
    void findByPageIdShouldReturnEmptyWhenMissingOrNotAnArticle() {

        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php"))
                        .withQueryParam("pageids", equalTo("99"))
                        .willReturn(json("""
                                {"query": {"pages": [{"pageid": 99, "ns": 0, "title": "Inconnu", "missing": true}]}}
                                """))
        );
        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php"))
                        .withQueryParam("pageids", equalTo("12"))
                        .willReturn(json("""
                                {"query": {"pages": [{"pageid": 12, "ns": 14, "title": "Catégorie:France"}]}}
                                """))
        );

        WikipediaClient client = apiClient();

        assertTrue(client.findByPageId(99).isEmpty());
        assertTrue(client.findByPageId(12).isEmpty());
    }

    @Test
    void shouldRetryWhenWikipediaReturns503() {
        String body = "{\"query\":\"Wikipedia\"}";

        wireMockServer.stubFor(
                get(urlEqualTo("/retry-503"))
                        .inScenario("Wikipedia retry")
                        .whenScenarioStateIs("Started")
                        .willReturn(aResponse().withStatus(503))
                        .willSetStateTo("Success")
        );

        wireMockServer.stubFor(
                get(urlEqualTo("/retry-503"))
                        .inScenario("Wikipedia retry")
                        .whenScenarioStateIs("Success")
                        .willReturn(
                                aResponse()
                                        .withStatus(200)
                                        .withHeader("Content-Type", "application/json")
                                        .withBody(body)
                        )
        );

        ResponseEntity<String> response =
                wikipediaClient.get("/retry-503");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(body, response.getBody());

        wireMockServer.verify(
                2,
                getRequestedFor(urlEqualTo("/retry-503"))
        );
    }

    @Test
    void shouldRetryWhenWikipediaReturns429() {
        String body = "{\"query\":\"Wikipedia\"}";

        wireMockServer.stubFor(
                get(urlEqualTo("/retry-429"))
                        .inScenario("Wikipedia rate limit")
                        .whenScenarioStateIs("Started")
                        .willReturn(aResponse().withStatus(429))
                        .willSetStateTo("Success")
        );

        wireMockServer.stubFor(
                get(urlEqualTo("/retry-429"))
                        .inScenario("Wikipedia rate limit")
                        .whenScenarioStateIs("Success")
                        .willReturn(
                                aResponse()
                                        .withStatus(200)
                                        .withHeader("Content-Type", "application/json")
                                        .withBody(body)
                        )
        );

        ResponseEntity<String> response =
                wikipediaClient.get("/retry-429");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(body, response.getBody());

        wireMockServer.verify(
                2,
                getRequestedFor(urlEqualTo("/retry-429"))
        );
    }

    @Test
    void shouldRetryOnInternalServerError500() {
        wireMockServer.stubFor(
                get(urlEqualTo("/w/api.php?action=error"))
                        .willReturn(serverError())
        );

        assertThrows(
                WikipediaUnavailableException.class,
                () -> wikipediaClient.get("/w/api.php?action=error")
        );

        wireMockServer.verify(
                3,
                getRequestedFor(urlEqualTo("/w/api.php?action=error"))
        );
    }
}
