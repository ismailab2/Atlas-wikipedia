package fr.atlas.atlas.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import fr.atlas.atlas.client.WikiPage;
import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.config.WikipediaHttpConfiguration;
import fr.atlas.atlas.config.WikipediaProperties;
import fr.atlas.atlas.exception.ArticleNotFoundException;
import fr.atlas.atlas.exception.DisambiguationPageException;
import fr.atlas.atlas.exception.InvalidRequestException;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.entity.Redirect;
import fr.atlas.atlas.persistence.repository.ArticleBatchRepository.DiscoveredArticle;
import fr.atlas.atlas.persistence.repository.ArticleRepository;
import fr.atlas.atlas.persistence.repository.RedirectRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.badRequest;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serviceUnavailable;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArticleVerificationServiceTest {

    private static final String API = "/w/api.php";
    private static final long ETATS_UNIS = 1377936;
    private static final long MERCURE = 2016;

    @Mock
    private ArticleRepository articleRepository;

    @Mock
    private RedirectRepository redirectRepository;

    private WireMockServer wikipedia;
    private ArticleVerificationService service;

    @BeforeEach
    void setUp() {
        wikipedia = new WireMockServer(wireMockConfig().dynamicPort());
        wikipedia.start();

        WikipediaProperties properties = new WikipediaProperties();
        properties.setBaseUrl(wikipedia.baseUrl() + API);
        properties.setConnectTimeout(Duration.ofSeconds(2));
        properties.setReadTimeout(Duration.ofSeconds(2));
        properties.setUserAgent("Atlas-test");

        WikipediaClient client = new WikipediaClient(
                new WikipediaHttpConfiguration().wikipediaRestClient(properties));
        service = new ArticleVerificationService(client, new ObjectMapper(), articleRepository, redirectRepository,
                new TransactionTemplate(mock(PlatformTransactionManager.class)));
    }

    @AfterEach
    void tearDown() {
        wikipedia.stop();
    }

    @Test
    void unArticleNormalEstVerifieEtEnregistre() {
        wikipedia.stubFor(get(urlPathEqualTo(API)).withQueryParam("pageids", equalTo("43029"))
                .willReturn(okJson("""
						{"query": {"pages": [{"pageid": 43029, "ns": 0, "title": "Moteur"}]}}
						""")));

        WikiPage page = service.verify(43029);

        assertEquals(43029, page.pageId());
        assertEquals("Moteur", page.title());
        assertFalse(page.disambiguation());
        verify(articleRepository).upsertAll(List.of(new DiscoveredArticle(43029, "Moteur", false)));
        verify(redirectRepository, never()).save(any());
    }

    @Test
    void unArticleRecemmentVerifieEstLuDansLeCacheSansAppelerWikipedia() {
        Article article = new Article(43029, "Moteur", false);
        article.markArticleFetched(Instant.now());
        when(articleRepository.findById(43029L)).thenReturn(Optional.of(article));

        WikiPage page = service.verify(43029);

        assertEquals("Moteur", page.title());
        verify(articleRepository, never()).upsertAll(any());
        wikipedia.verify(0, getRequestedFor(anyUrl()));
    }

    @Test
    void unArticleVerifieIlYAPlusDeTrenteJoursEstRafraichi() {
        Article article = new Article(43029, "Ancien titre", false);
        article.markArticleFetched(Instant.now().minus(Duration.ofDays(31)));
        when(articleRepository.findById(43029L)).thenReturn(Optional.of(article));
        wikipedia.stubFor(get(urlPathEqualTo(API)).withQueryParam("pageids", equalTo("43029"))
                .willReturn(okJson("""
                        {"query":{"pages":[{"pageid":43029,"title":"Moteur"}]}}
                        """)));

        WikiPage page = service.verify(43029);

        assertEquals("Moteur", page.title());
        verify(articleRepository).upsertAll(List.of(new DiscoveredArticle(43029, "Moteur", false)));
        wikipedia.verify(1, getRequestedFor(urlPathEqualTo(API)));
    }

    @Test
    void uneRedirectionMeneAuVraiArticleEtEstEnregistree() {
        wikipedia.stubFor(get(urlPathEqualTo(API)).withQueryParam("titles", equalTo("USA"))
                .willReturn(okJson("""
						{"query": {
						  "redirects": [{"from": "USA", "to": "États-Unis"}],
						  "pages": [{"pageid": 1377936, "ns": 0, "title": "États-Unis"}]
						}}
						""")));

        WikiPage page = service.verifyTitle("USA");

        assertEquals(ETATS_UNIS, page.pageId());
        assertEquals("États-Unis", page.title());
        ArgumentCaptor<Redirect> saved = ArgumentCaptor.forClass(Redirect.class);
        verify(redirectRepository).save(saved.capture());
        assertEquals("USA", saved.getValue().getFromTitle());
        assertEquals(ETATS_UNIS, saved.getValue().getToPageId());
    }

    @Test
    void uneRedirectionRecenteEnBaseEviteLAppelAWikipedia() {
        Article target = new Article(ETATS_UNIS, "États-Unis", false);
        target.markArticleFetched(Instant.now());
        when(redirectRepository.findById("USA"))
                .thenReturn(Optional.of(new Redirect("USA", ETATS_UNIS, Instant.now())));
        when(articleRepository.findById(ETATS_UNIS))
                .thenReturn(Optional.of(target));

        WikiPage page = service.verifyTitle("USA");

        assertEquals("États-Unis", page.title());
        wikipedia.verify(0, getRequestedFor(anyUrl()));
    }

    @Test
    void uneRedirectionDePlusDe30JoursEstReverifiee() {
        when(redirectRepository.findById("USA"))
                .thenReturn(Optional.of(new Redirect("USA", ETATS_UNIS, Instant.now().minus(Duration.ofDays(40)))));
        wikipedia.stubFor(get(urlPathEqualTo(API)).withQueryParam("titles", equalTo("USA"))
                .willReturn(okJson("""
						{"query": {
						  "redirects": [{"from": "USA", "to": "États-Unis"}],
						  "pages": [{"pageid": 1377936, "ns": 0, "title": "États-Unis"}]
						}}
						""")));

        service.verifyTitle("USA");

        wikipedia.verify(1, getRequestedFor(urlPathEqualTo(API)));
    }

    @Test
    void unArticleInexistantDonneArticleNotFound() {
        wikipedia.stubFor(get(urlPathEqualTo(API)).withQueryParam("titles", equalTo("ArticleInexistant123"))
                .willReturn(okJson("""
						{"query": {"pages": [{"ns": 0, "title": "ArticleInexistant123", "missing": true}]}}
						""")));

        assertThrows(ArticleNotFoundException.class, () -> service.verifyTitle("ArticleInexistant123"));
        verify(articleRepository, never()).upsertAll(any());
    }

    @Test
    void unePageDHomonymieEstSignaleeMaisPasExplorable() {
        wikipedia.stubFor(get(urlPathEqualTo(API)).withQueryParam("pageids", equalTo("2016"))
                .willReturn(okJson("""
						{"query": {"pages": [
						  {"pageid": 2016, "ns": 0, "title": "Mercure", "pageprops": {"disambiguation": ""}}
						]}}
						""")));

        assertTrue(service.verify(MERCURE).disambiguation());
        assertThrows(DisambiguationPageException.class, () -> service.requireExplorable(MERCURE));
    }

    @Test
    void unTitreAvecUneBarreVerticaleEstRefuse() {
        assertThrows(InvalidRequestException.class, () -> service.verifyTitle("France|Allemagne"));
        wikipedia.verify(0, getRequestedFor(anyUrl()));
    }

    @Test
    void wikipediaIndisponibleDonneWikipediaUnavailable() {
        wikipedia.stubFor(get(urlPathEqualTo(API)).willReturn(serviceUnavailable()));

        assertThrows(WikipediaUnavailableException.class, () -> service.verify(43029));
    }

    @Test
    void unRefusDeWikipediaDonneWikipediaUnavailableEtNonUneErreurInterne() {
        wikipedia.stubFor(get(urlPathEqualTo(API)).willReturn(badRequest()));

        assertThrows(WikipediaUnavailableException.class, () -> service.verify(43029));
    }

}
