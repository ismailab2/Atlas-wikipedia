package fr.atlas.atlas.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import fr.atlas.atlas.client.WikiPage;
import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.config.WikipediaHttpConfiguration;
import fr.atlas.atlas.config.WikipediaProperties;
import fr.atlas.atlas.dto.SummaryResponse;
import fr.atlas.atlas.exception.ArticleNotFoundException;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.repository.ArticleRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import static com.github.tomakehurst.wiremock.client.WireMock.badRequest;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static org.mockito.Mockito.never;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serviceUnavailable;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArticleSummaryServiceTest {

    private static final long MOTEUR = 43029;
    private static final String SUMMARY_MOTEUR = "/api/rest_v1/page/summary/Moteur";

    @Mock
    private ArticleRepository articleRepository;

    @Mock
    private ArticleVerificationService verificationService;

    private WireMockServer wikipedia;
    private ArticleSummaryService service;

    @BeforeEach
    void setUp() {
        wikipedia = new WireMockServer(wireMockConfig().dynamicPort());
        wikipedia.start();

        WikipediaProperties properties = new WikipediaProperties();
        properties.setBaseUrl(wikipedia.baseUrl() + "/w/api.php");
        properties.setRestBaseUrl(wikipedia.baseUrl() + "/api/rest_v1");
        properties.setConnectTimeout(Duration.ofSeconds(2));
        properties.setReadTimeout(Duration.ofSeconds(2));
        properties.setUserAgent("Atlas-test");
        WikipediaClient client = new WikipediaClient(new WikipediaHttpConfiguration().wikipediaRestClient(properties));
        service = new ArticleSummaryService(client, new ObjectMapper(), verificationService, articleRepository,
                properties);
    }

    @AfterEach
    void tearDown() {
        wikipedia.stop();
    }

    /** L'article tel que la vérification (US-15) vient de l'enregistrer : sans résumé. */
    private void articleVerifie(long pageId, String title, boolean disambiguation) {
        when(verificationService.verify(pageId)).thenReturn(new WikiPage(pageId, title, disambiguation));
        when(articleRepository.findById(pageId))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(new Article(pageId, title, disambiguation)));
        when(articleRepository.save(any(Article.class))).then(returnsFirstArg());
    }

    @Test
    void recupereLeResumeAvecImage() {
        articleVerifie(MOTEUR, "Moteur", false);
        wikipedia.stubFor(get(urlEqualTo(SUMMARY_MOTEUR)).willReturn(okJson("""
                {
                  "type": "standard",
                  "title": "Moteur",
                  "pageid": 43029,
                  "description": "machine permettant de convertir de l'énergie en mouvement mécanique",
                  "extract": "Un moteur est une machine...",
                  "thumbnail": { "source": "https://upload.wikimedia.org/moteur.jpg", "width": 330, "height": 259 },
                  "content_urls": { "desktop": { "page": "https://fr.wikipedia.org/wiki/Moteur" } },
                  "timestamp": "2026-08-01T17:20:16Z"
                }""")));

        SummaryResponse summary = service.getSummary(MOTEUR);

        assertEquals(MOTEUR, summary.pageId());
        assertEquals("Moteur", summary.title());
        assertEquals("Un moteur est une machine...", summary.extract());
        assertEquals("https://upload.wikimedia.org/moteur.jpg", summary.thumbnailUrl());
        assertEquals("https://fr.wikipedia.org/wiki/Moteur", summary.wikipediaUrl());
        assertFalse(summary.disambiguation());
        assertFalse(summary.fromCache());

        ArgumentCaptor<Article> saved = ArgumentCaptor.forClass(Article.class);
        verify(articleRepository).save(saved.capture());
        assertEquals(Instant.parse("2026-08-01T17:20:16Z"), saved.getValue().getLastModifiedAt());
        assertTrue(saved.getValue().getSummaryFetchedAt() != null);
    }

    @Test
    void recupereLeResumeSansImage() {
        articleVerifie(MOTEUR, "Moteur", false);
        wikipedia.stubFor(get(urlEqualTo(SUMMARY_MOTEUR)).willReturn(okJson("""
                { "type": "standard", "title": "Moteur", "extract": "Un moteur est une machine...",
                  "content_urls": { "desktop": { "page": "https://fr.wikipedia.org/wiki/Moteur" } } }""")));

        SummaryResponse summary = service.getSummary(MOTEUR);

        assertNull(summary.thumbnailUrl());
        assertNull(summary.description());
        assertEquals("Un moteur est une machine...", summary.extract());
    }

    @Test
    void neRenvoieNiNEnregistreUnLienDangereux() {
        articleVerifie(MOTEUR, "Moteur", false);
        wikipedia.stubFor(get(urlEqualTo(SUMMARY_MOTEUR)).willReturn(okJson("""
                { "type": "standard", "title": "Moteur", "extract": "Un moteur est une machine...",
                  "thumbnail": { "source": "https://evil.example/piege.jpg" },
                  "content_urls": { "desktop": { "page": "javascript:alert(1)" } } }""")));

        SummaryResponse summary = service.getSummary(MOTEUR);

        assertNull(summary.thumbnailUrl());
        assertNull(summary.wikipediaUrl());
        ArgumentCaptor<Article> saved = ArgumentCaptor.forClass(Article.class);
        verify(articleRepository).save(saved.capture());
        assertNull(saved.getValue().getThumbnailUrl());
        assertNull(saved.getValue().getWikipediaUrl());
    }

    @Test
    void unArticleSansResumeEstAccepte() {
        articleVerifie(MOTEUR, "Moteur", false);
        wikipedia.stubFor(get(urlEqualTo(SUMMARY_MOTEUR)).willReturn(okJson("""
                { "type": "standard", "title": "Moteur", "extract": "" }""")));

        SummaryResponse summary = service.getSummary(MOTEUR);

        assertEquals("Moteur", summary.title());
        assertNull(summary.extract());
    }

    @Test
    void signaleUnePageDHomonymie() {
        articleVerifie(2016, "Mercure", false);
        wikipedia.stubFor(get(urlEqualTo("/api/rest_v1/page/summary/Mercure")).willReturn(okJson("""
                { "type": "disambiguation", "title": "Mercure", "extract": "Mercure peut désigner :" }""")));

        assertTrue(service.getSummary(2016).disambiguation());
    }

    @Test
    void encodeLesTitresAvecEspacesEtCaracteresSpeciaux() {
        articleVerifie(49492, "Moteur Diesel / Rudolf", false);
        wikipedia.stubFor(get(anyUrl()).willReturn(okJson("""
                { "type": "standard", "title": "Moteur Diesel", "extract": "..." }""")));

        service.getSummary(49492);

        wikipedia.verify(getRequestedFor(urlEqualTo("/api/rest_v1/page/summary/Moteur%20Diesel%20%2F%20Rudolf")));
    }

    @Test
    void unResumeRecentEstLuDansLeCacheSansAppelerWikipedia() {
        Article moteur = new Article(MOTEUR, "Moteur", false);
        moteur.applySummary("description", "Un moteur est une machine...", null,
                "https://fr.wikipedia.org/wiki/Moteur", null, Instant.now().minus(2, ChronoUnit.DAYS));
        when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(moteur));

        SummaryResponse summary = service.getSummary(MOTEUR);

        assertTrue(summary.fromCache());
        assertEquals("Un moteur est une machine...", summary.extract());
        verify(verificationService, never()).verify(MOTEUR);
        assertEquals(0, wikipedia.getAllServeEvents().size());
    }

    @Test
    void unArticleInexistantRenvoieArticleNotFound() {
        when(articleRepository.findById(999L)).thenReturn(Optional.empty());
        when(verificationService.verify(999)).thenThrow(new ArticleNotFoundException(999));

        assertThrows(ArticleNotFoundException.class, () -> service.getSummary(999));
    }

    @Test
    void unResumeIntrouvableSurWikipediaRenvoieArticleNotFound() {
        when(verificationService.verify(MOTEUR)).thenReturn(new WikiPage(MOTEUR, "Moteur", false));
        when(articleRepository.findById(MOTEUR)).thenReturn(Optional.empty());
        wikipedia.stubFor(get(urlEqualTo(SUMMARY_MOTEUR)).willReturn(notFound()));

        assertThrows(ArticleNotFoundException.class, () -> service.getSummary(MOTEUR));
    }

    @Test
    void wikipediaIndisponibleRenvoieLAncienResumeEnCache() {
        Article moteur = new Article(MOTEUR, "Moteur", false);
        moteur.applySummary("description", "Ancien résumé", null, null, null,
                Instant.now().minus(60, ChronoUnit.DAYS));
        when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(moteur));
        wikipedia.stubFor(get(urlEqualTo(SUMMARY_MOTEUR)).willReturn(serviceUnavailable()));

        SummaryResponse summary = service.getSummary(MOTEUR);

        assertTrue(summary.fromCache());
        assertEquals("Ancien résumé", summary.extract());
    }

    @Test
    void wikipediaIndisponibleSansCacheRenvoieWikipediaUnavailable() {
        when(articleRepository.findById(MOTEUR)).thenReturn(Optional.empty());
        when(verificationService.verify(MOTEUR)).thenReturn(new WikiPage(MOTEUR, "Moteur", false));
        wikipedia.stubFor(get(urlEqualTo(SUMMARY_MOTEUR)).willReturn(serviceUnavailable()));

        assertThrows(WikipediaUnavailableException.class, () -> service.getSummary(MOTEUR));
    }

    @Test
    void recupereLeResumeAPartirDUnTitreRedirige() {
        when(verificationService.verifyTitle("USA")).thenReturn(new WikiPage(1377936, "États-Unis", false));
        articleVerifie(1377936, "États-Unis", false);
        wikipedia.stubFor(get(anyUrl()).willReturn(okJson("""
                { "type": "standard", "title": "États-Unis", "extract": "Les États-Unis..." }""")));

        SummaryResponse summary = service.getSummaryByTitle("USA");

        assertEquals(1377936, summary.pageId());
        assertEquals("États-Unis", summary.title());
    }
    @Test
    void wikipediaIndisponibleAvecCacheSansResumeRenvoieWikipediaUnavailable() {
        Article article = new Article(MOTEUR, "Moteur", false);
        article.applySummary(
                null,
                null,
                null,
                null,
                null,
                Instant.now().minus(60, ChronoUnit.DAYS)
        );

        when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(article));

        wikipedia.stubFor(get(urlEqualTo(SUMMARY_MOTEUR))
                .willReturn(serviceUnavailable()));

        assertThrows(
                WikipediaUnavailableException.class,
                () -> service.getSummary(MOTEUR)
        );
    }

    @Test
    void unArticleConnuNAppelleWikipediaQuUneFois() {
        Article moteur = new Article(MOTEUR, "Moteur", false);
        moteur.applySummary(null, "Ancien résumé", null, null, null, Instant.now().minus(40, ChronoUnit.DAYS));
        when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(moteur));
        when(articleRepository.save(any(Article.class))).then(returnsFirstArg());
        wikipedia.stubFor(get(urlEqualTo(SUMMARY_MOTEUR)).willReturn(okJson("""
                { "type": "standard", "title": "Moteur", "pageid": 43029, "extract": "Nouveau résumé" }""")));

        SummaryResponse summary = service.getSummary(MOTEUR);

        assertEquals("Nouveau résumé", summary.extract());
        verify(verificationService, never()).verify(MOTEUR);
        wikipedia.verify(1, getRequestedFor(anyUrl()));
    }

    @Test
    void unTitreObsoleteRepasseParLaVerification() {
        when(articleRepository.findById(MOTEUR))
                .thenReturn(Optional.of(new Article(MOTEUR, "Ancien titre", false)))
                .thenReturn(Optional.of(new Article(MOTEUR, "Moteur", false)));
        when(articleRepository.save(any(Article.class))).then(returnsFirstArg());
        when(verificationService.verify(MOTEUR)).thenReturn(new WikiPage(MOTEUR, "Moteur", false));
        wikipedia.stubFor(get(urlEqualTo("/api/rest_v1/page/summary/Ancien%20titre")).willReturn(notFound()));
        wikipedia.stubFor(get(urlEqualTo(SUMMARY_MOTEUR)).willReturn(okJson("""
                { "type": "standard", "title": "Moteur", "pageid": 43029, "extract": "Un moteur..." }""")));

        SummaryResponse summary = service.getSummary(MOTEUR);

        assertEquals("Moteur", summary.title());
        assertEquals("Un moteur...", summary.extract());
    }

    @Test
    void uneRequeteRefuseeParWikipediaEstUneIndisponibilite() {
        when(articleRepository.findById(MOTEUR)).thenReturn(Optional.empty());
        when(verificationService.verify(MOTEUR)).thenReturn(new WikiPage(MOTEUR, "Moteur", false));
        wikipedia.stubFor(get(urlEqualTo(SUMMARY_MOTEUR)).willReturn(badRequest()));

        assertThrows(WikipediaUnavailableException.class, () -> service.getSummary(MOTEUR));
    }

}
