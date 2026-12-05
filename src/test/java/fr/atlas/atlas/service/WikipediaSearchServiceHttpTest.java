package fr.atlas.atlas.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;

import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.config.WikipediaHttpConfiguration;
import fr.atlas.atlas.config.WikipediaProperties;
import fr.atlas.atlas.dto.SearchResponse;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.entity.Redirect;
import fr.atlas.atlas.persistence.repository.ArticleBatchRepository.DiscoveredArticle;
import fr.atlas.atlas.persistence.repository.ArticleRepository;
import fr.atlas.atlas.persistence.repository.RedirectRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WikipediaSearchServiceHttpTest {
    private WireMockServer wireMockServer;
    private WikipediaSearchService searchService;
    private ArticleRepository articleRepository;
    private RedirectRepository redirectRepository;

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
                new WikipediaClient(restClient);

        articleRepository = mock(ArticleRepository.class);
        redirectRepository = mock(RedirectRepository.class);
        ArticleVerificationService verificationService = new ArticleVerificationService(
                wikipediaClient,
                new ObjectMapper(),
                articleRepository,
                redirectRepository,
                new TransactionTemplate(mock(PlatformTransactionManager.class)));
        searchService = new WikipediaSearchService(
                wikipediaClient,
                new ObjectMapper(),
                verificationService
        );
    }

    @AfterEach
    void tearDown() {
        if (wireMockServer != null && wireMockServer.isRunning()) {
            wireMockServer.stop();
        }
    }

    @Test
    void suggestionsRespectentLaLimiteEtLeClassementWikipedia() {
        wireMockServer.stubFor(get(urlPathEqualTo("/w/api.php"))
                .withQueryParam("action", equalTo("query"))
                .withQueryParam("generator", equalTo("prefixsearch"))
                .withQueryParam("gpssearch", equalTo("mot"))
                .withQueryParam("gpslimit", equalTo("2"))
                .withQueryParam("gpsnamespace", equalTo("0"))
                .withQueryParam("prop", equalTo("pageprops"))
                .withQueryParam("ppprop", equalTo("disambiguation"))
                .withQueryParam("format", equalTo("json"))
                .willReturn(okJson("""
                    {"query":{"pages":{
                      "300":{"pageid":300,"title":"Moteur Diesel","index":3},
                      "-1":{"title":"Invalide","invalid":"","index":0},
                      "0":{"title":"Sans identifiant","index":0},
                      "-2":{"title":"Absent","missing":"","index":0},
                      "100":{"pageid":100,"title":"Mot","index":1},
                      "200":{"pageid":200,"title":"Moteur","index":2,"pageprops":{"disambiguation":""}}
                    }}}
                    """)));

        var results = searchService.suggest("mot", 2).results();

        assertEquals(2, results.size());
        assertEquals(100, results.get(0).pageId());
        assertEquals("Mot", results.get(0).title());
        assertEquals(200, results.get(1).pageId());
        assertTrue(results.get(1).disambiguation());
        wireMockServer.verify(1, getRequestedFor(urlPathEqualTo("/w/api.php")));
    }

    @Test
    void suggestionsEncodentLesEspacesEtCaracteresSpeciaux() {
        String query = "L'été & C++";
        wireMockServer.stubFor(get(urlPathEqualTo("/w/api.php"))
                .withQueryParam("gpssearch", equalTo(query))
                .willReturn(okJson("{\"query\":{\"pages\":{}}}")));

        assertTrue(searchService.suggest(query, 10).results().isEmpty());
        wireMockServer.verify(getRequestedFor(urlPathEqualTo("/w/api.php"))
                .withQueryParam("gpssearch", equalTo(query)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"batchcomplete\":\"\"}", "{\"query\":{\"pages\":{}}}"})
    void suggestionsSansResultatRenvoientUneListeVide(String body) {
        wireMockServer.stubFor(get(urlPathEqualTo("/w/api.php")).willReturn(okJson(body)));
        assertTrue(searchService.suggest("introuvable", 10).results().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 429, 503})
    void suggestionsRemontentLesErreursHttp(int status) {
        wireMockServer.stubFor(get(urlPathEqualTo("/w/api.php"))
                .willReturn(aResponse().withStatus(status)));
        assertThrows(WikipediaUnavailableException.class, () -> searchService.suggest("mot", 10));
    }

    @Test
    void suggestionsTraitentUneReponseIllisibleCommeUneIndisponibilite() {
        wireMockServer.stubFor(get(urlPathEqualTo("/w/api.php"))
                .willReturn(aResponse().withStatus(200).withBody("<html>pas du JSON</html>")));
        assertThrows(WikipediaUnavailableException.class, () -> searchService.suggest("mot", 10));
    }

    @Test
    void suggestionsRemontentUneErreurMediaWikiMemeAvecHttp200() {
        wireMockServer.stubFor(get(urlPathEqualTo("/w/api.php"))
                .willReturn(okJson("{\"error\":{\"code\":\"ratelimited\"}}")));
        assertThrows(WikipediaUnavailableException.class, () -> searchService.suggest("mot", 10));
    }

    @Test
    void suggestionsRestentEnTempsReelMemeSiUnArticleExactEstEnCache() {
        Article cached = new Article(43029, "Mot", false);
        cached.markArticleFetched(Instant.now());
        when(articleRepository.findByTitle("Mot")).thenReturn(Optional.of(cached));
        wireMockServer.stubFor(get(urlPathEqualTo("/w/api.php"))
                .withQueryParam("generator", equalTo("prefixsearch"))
                .withQueryParam("gpssearch", equalTo("Mot"))
                .willReturn(okJson("{\"query\":{\"pages\":{}}}")));

        SearchResponse response = searchService.suggest("Mot", 10);

        assertTrue(response.results().isEmpty());
        wireMockServer.verify(1, getRequestedFor(urlPathEqualTo("/w/api.php"))
                .withQueryParam("generator", equalTo("prefixsearch")));
        verify(articleRepository, never()).findByTitle("Mot");
    }

    @Test
    void rechercheExacteLitUnArticleFraisSansAppelerWikipedia() {
        Article cached = new Article(2016, "Mercure", true);
        cached.markArticleFetched(Instant.now());
        when(articleRepository.findByTitle("Mercure")).thenReturn(Optional.of(cached));

        SearchResponse response = searchService.search("Mercure", 10);

        assertEquals(1, response.results().size());
        assertEquals(2016, response.results().get(0).pageId());
        assertEquals("Mercure", response.results().get(0).title());
        assertTrue(response.results().get(0).disambiguation());
        wireMockServer.verify(0, getRequestedFor(anyUrl()));
        verify(articleRepository, never()).upsertAll(any());
    }

    @Test
    void rechercheExacteSuitUneRedirectionFraicheEnCacheSansAppelerWikipedia() {
        Article target = new Article(1377936, "États-Unis", false);
        target.markArticleFetched(Instant.now());
        when(redirectRepository.findById("USA"))
                .thenReturn(Optional.of(new Redirect("USA", 1377936, Instant.now())));
        when(articleRepository.findById(1377936L)).thenReturn(Optional.of(target));

        SearchResponse response = searchService.search("USA", 10);

        assertEquals(1, response.results().size());
        assertEquals(1377936, response.results().get(0).pageId());
        assertEquals("États-Unis", response.results().get(0).title());
        wireMockServer.verify(0, getRequestedFor(anyUrl()));
    }

    @Test
    void rechercheExacteRafraichitUnArticleExpireEtLePersiste() {
        Article cached = new Article(2016, "Mercure", false);
        cached.markArticleFetched(Instant.now().minus(Duration.ofDays(31)));
        when(articleRepository.findByTitle("Mercure")).thenReturn(Optional.of(cached));
        wireMockServer.stubFor(get(urlPathEqualTo("/w/api.php"))
                .withQueryParam("titles", equalTo("Mercure"))
                .withQueryParam("formatversion", equalTo("2"))
                .willReturn(okJson("""
                        {"query":{"pages":[{"pageid":2016,"title":"Mercure",
                        "pageprops":{"disambiguation":""}}]}}
                        """)));

        SearchResponse response = searchService.search("Mercure", 10);

        assertEquals(1, response.results().size());
        assertTrue(response.results().get(0).disambiguation());
        wireMockServer.verify(1, getRequestedFor(urlPathEqualTo("/w/api.php"))
                .withQueryParam("titles", equalTo("Mercure")));
        verify(articleRepository).upsertAll(List.of(new DiscoveredArticle(2016, "Mercure", true)));
    }

    @Test
    void transmetCorrectementUnTitreAvecEspacesEtCaracteresSpeciaux() {

        String query = "Jean-Jacques Rousseau & Économie";

        String json = """
                {
                  "query": {
                    "pages": [{
                        "pageid": 456,
                        "title": "Jean-Jacques Rousseau",
                        "pageprops": {}
                    }]
                  }
                }
                """;


            wireMockServer.stubFor(
                    get(urlPathEqualTo("/w/api.php"))
                            .withQueryParam("action", equalTo("query"))
                            .withQueryParam("titles", equalTo(query))
                            .withQueryParam("redirects", equalTo("1"))
                            .withQueryParam("prop", equalTo("info|pageprops"))
                            .withQueryParam("ppprop", equalTo("disambiguation"))
                            .withQueryParam("format", equalTo("json"))
                            .withQueryParam("formatversion", equalTo("2"))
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
                    "pages": [{
                        "pageid": 456,
                        "title": "Jean-Jacques Rousseau",
                        "pageprops": {}
                    }]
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
        verify(redirectRepository).save(any(Redirect.class));
    }

    @Test
    void identifieUnePageHomonymieDepuisLaReponseWikipedia() {
        String json = """
                {
                "query": {
                    "pages": [{
                        "pageid": 789,
                        "title": "Mercure",
                        "pageprops": {
                        "disambiguation": ""
                        }
                    }]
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
                    "pages": [{
                        "ns": 0,
                        "title": "Titre inexistant",
                        "missing": ""
                    }]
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

    @Test
    void suggestionsRemplacentLesRedirectionsParLeurArticleCible() {
        wireMockServer.stubFor(get(urlPathEqualTo("/w/api.php"))
                .withQueryParam("gpssearch", equalTo("USA"))
                .withQueryParam("redirects", equalTo("1"))
                .willReturn(okJson("""
                    {"query":{
                      "redirects":[{"from":"USA","to":"États-Unis","index":1}],
                      "pages":{"3392":{"pageid":3392,"title":"États-Unis","index":1}}
                    }}
                    """)));

        var results = searchService.suggest("USA", 10).results();

        assertEquals(1, results.size());
        assertEquals(3392, results.get(0).pageId());
        assertEquals("États-Unis", results.get(0).title());
    }
}
