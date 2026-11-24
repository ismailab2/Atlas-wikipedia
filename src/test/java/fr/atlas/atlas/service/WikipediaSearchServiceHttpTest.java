package fr.atlas.atlas.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;

import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.config.WikipediaHttpConfiguration;
import fr.atlas.atlas.config.WikipediaProperties;
import fr.atlas.atlas.dto.SearchResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.RestClient;

import java.time.Duration;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WikipediaSearchServiceHttpTest {
    private WireMockServer wireMockServer;
    private WikipediaSearchService searchService;

    @BeforeEach
    void setUp() {
        wireMockServer = new WireMockServer(
                wireMockConfig().dynamicPort()
        );
        wireMockServer.start();

        WikipediaProperties properties = new WikipediaProperties();
        properties.setBaseUrl(
                wireMockServer.baseUrl() + "/w/api.php"
        );
        properties.setConnectTimeout(Duration.ofSeconds(2));
        properties.setReadTimeout(Duration.ofSeconds(2));
        properties.setUserAgent("Atlas/0.0.1");

        RestClient restClient =
                new WikipediaHttpConfiguration()
                        .wikipediaRestClient(properties);

        WikipediaClient wikipediaClient =
                new WikipediaClient(restClient, new ObjectMapper());

        searchService = new WikipediaSearchService(
                wikipediaClient,
                new ObjectMapper()
        );
    }

    @AfterEach
    void tearDown() {
        if (wireMockServer != null && wireMockServer.isRunning()) {
            wireMockServer.stop();
        }
    }

    @Test
    void transmetCorrectementUnTitreAvecEspacesEtCaracteresSpeciaux() {

        String query = "Jean-Jacques Rousseau & Économie";

        String json = """
                {
                  "query": {
                    "pages": {
                      "456": {
                        "pageid": 456,
                        "title": "Jean-Jacques Rousseau",
                        "pageprops": {}
                      }
                    }
                  }
                }
                """;


            wireMockServer.stubFor(
                    get(urlPathEqualTo("/w/api.php"))
                            .withQueryParam("action", equalTo("query"))
                            .withQueryParam("titles", equalTo(query))
                            .withQueryParam("redirects", equalTo("1"))
                            .withQueryParam("prop", equalTo("pageprops"))
                            .withQueryParam("ppprop", equalTo("disambiguation"))
                            .withQueryParam("format", equalTo("json"))
                            .willReturn(
                                    aResponse()
                                            .withStatus(200)
                                            .withHeader(
                                                    "Content-Type",
                                                    "application/json"
                                            )
                                            .withBody(json)
                            )
            );


      

        SearchResponse response = searchService.search(query, 10);

        assertEquals(1, response.results().size());
        assertEquals(456, response.results().get(0).pageId());
        assertEquals( "Jean-Jacques Rousseau",
                response.results().get(0).title()
        );
        assertFalse(response.results().get(0).disambiguation());

       wireMockServer.verify(
                getRequestedFor(urlPathEqualTo("/w/api.php"))
                        .withQueryParam("action", equalTo("query"))
                        .withQueryParam("titles", equalTo(query))
                        .withQueryParam("redirects", equalTo("1"))
        );
    }

    @Test
    void utiliseLeTitreCanoniqueApresUneRedirection() {
        String json = """
                {
                "query": {
                    "redirects": [
                    {
                        "from": "J.-J. Rousseau",
                        "to": "Jean-Jacques Rousseau"
                    }
                    ],
                    "pages": {
                    "456": {
                        "pageid": 456,
                        "title": "Jean-Jacques Rousseau",
                        "pageprops": {}
                    }
                    }
                }
                }
                """;

        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php"))
                        .willReturn(
                                aResponse()
                                        .withStatus(200)
                                        .withHeader(
                                                "Content-Type",
                                                "application/json"
                                        )
                                        .withBody(json)
                        )
        );

        SearchResponse response =
                searchService.search("J.-J. Rousseau", 10);

        assertEquals(1, response.results().size());
        assertEquals(456, response.results().get(0).pageId());
        assertEquals(
                "Jean-Jacques Rousseau",
                response.results().get(0).title()
        );
    }

    @Test
    void identifieUnePageHomonymieDepuisLaReponseWikipedia() {
        String json = """
                {
                "query": {
                    "pages": {
                    "789": {
                        "pageid": 789,
                        "title": "Mercure",
                        "pageprops": {
                        "disambiguation": ""
                        }
                    }
                    }
                }
                }
                """;

        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php"))
                        .willReturn(
                                aResponse()
                                        .withStatus(200)
                                        .withHeader(
                                                "Content-Type",
                                                "application/json"
                                        )
                                        .withBody(json)
                        )
        );

        SearchResponse response = searchService.search("Mercure", 10);
        assertEquals(1, response.results().size());
        assertEquals(789, response.results().get(0).pageId());
        assertEquals("Mercure", response.results().get(0).title());
        assertTrue(response.results().get(0).disambiguation());
    }

    @Test
    void retourneUneListeVideQuandLeTitreNExistePas() {
        String json = """
                {
                "query": {
                    "pages": {
                    "-1": {
                        "ns": 0,
                        "title": "Titre inexistant",
                        "missing": ""
                    }
                    }
                }
                }
                """;

        wireMockServer.stubFor(
                get(urlPathEqualTo("/w/api.php"))
                        .willReturn(
                                aResponse()
                                        .withStatus(200)
                                        .withHeader(
                                                "Content-Type",
                                                "application/json"
                                        )
                                        .withBody(json)
                        )
        );

        SearchResponse response = searchService.search("Titre inexistant", 10);
        assertTrue(response.results().isEmpty());
    }
}
