package fr.atlas.atlas.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fr.atlas.atlas.client.WikiPage;
import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.config.WikipediaProperties;
import fr.atlas.atlas.dto.SummaryResponse;
import fr.atlas.atlas.exception.ArticleNotFoundException;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.repository.ArticleRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/**
 * Résumé d'un article pour le panneau de détails (US-18) : depuis le cache s'il a moins de 30 jours,
 * sinon depuis l'API REST de Wikipédia ({@code page/summary}), puis mise en cache.
 * <p>
 * Si Wikipédia ne répond pas, un résumé déjà en cache est renvoyé même s'il est ancien.
 */
@Service
public class ArticleSummaryService {

    private static final Duration CACHE_TTL = Duration.ofDays(30);

    private final WikipediaClient wikipediaClient;
    private final ObjectMapper objectMapper;
    private final ArticleVerificationService verificationService;
    private final ArticleRepository articleRepository;
    private final String summaryUrl;

    public ArticleSummaryService(WikipediaClient wikipediaClient, ObjectMapper objectMapper,
                                 ArticleVerificationService verificationService, ArticleRepository articleRepository,
                                 WikipediaProperties properties) {
        this.wikipediaClient = wikipediaClient;
        this.objectMapper = objectMapper;
        this.verificationService = verificationService;
        this.articleRepository = articleRepository;
        this.summaryUrl = properties.getRestBaseUrl() + "/page/summary/{title}";
    }

    /**
     * @throws ArticleNotFoundException si l'article n'existe pas
     * @throws WikipediaUnavailableException si Wikipédia ne répond pas et que le résumé n'est pas en cache
     */
    public SummaryResponse getSummary(long pageId) {
        Optional<Article> cached = articleRepository.findById(pageId);
        if (cached.filter(this::isFresh).isPresent()) {
            return toResponse(cached.get(), true);
        }
        try {
            WikiPage page = verificationService.verify(pageId);
            return fetchAndStore(page);
        } catch (WikipediaUnavailableException exception) {
            return cached
                    .filter(article -> article.getSummaryFetchedAt() != null)
                    .filter(this::hasUsableSummary)
                    .map(article -> toResponse(article, true))
                    .orElseThrow(() -> exception);
        }
    }

    /** Résumé à partir d'un titre ; les redirections sont suivies (« USA » → États-Unis). */
    public SummaryResponse getSummaryByTitle(String title) {
        return getSummary(verificationService.verifyTitle(title).pageId());
    }

    private SummaryResponse fetchAndStore(WikiPage page) {
        JsonNode summary = fetchSummary(page);

        // l'article vient d'être enregistré par la vérification : on le relit pour ne pas écraser son titre
        Article article = articleRepository.findById(page.pageId())
                .orElseThrow(() -> new ArticleNotFoundException(page.pageId()));
        article.markAsDisambiguation(page.disambiguation() || "disambiguation".equals(summary.path("type").asText()));
        article.applySummary(
                text(summary, "description"),
                text(summary, "extract"),
                text(summary.path("thumbnail"), "source"),
                text(summary.path("content_urls").path("desktop"), "page"),
                parseInstant(text(summary, "timestamp")),
                Instant.now());
        return toResponse(articleRepository.save(article), false);
    }

    private JsonNode fetchSummary(WikiPage page) {
        ResponseEntity<String> response = wikipediaClient.get(summaryUrl, page.title());
        if (response.getStatusCode().value() == 404) {
            throw new ArticleNotFoundException(page.pageId());
        }
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new WikipediaUnavailableException(
                    new IllegalStateException("Erreur HTTP Wikipédia : " + response.getStatusCode()));
        }
        try {
            return objectMapper.readTree(response.getBody());
        } catch (JsonProcessingException exception) {
            throw new WikipediaUnavailableException(exception);
        }
    }

    private boolean isFresh(Article article) {
        return article.getSummaryFetchedAt() != null
                && article.getSummaryFetchedAt().isAfter(Instant.now().minus(CACHE_TTL));
    }

    private boolean hasUsableSummary(Article article) {
        return (article.getExtract() != null && !article.getExtract().isBlank())
                || (article.getDescription() != null && !article.getDescription().isBlank());
    }

    private static SummaryResponse toResponse(Article article, boolean fromCache) {
        return new SummaryResponse(article.getPageId(), article.getTitle(), article.getDescription(),
                article.getExtract(), article.getThumbnailUrl(), article.getWikipediaUrl(),
                article.isDisambiguation(), fromCache);
    }

    /** Valeur texte d'un champ, ou {@code null} s'il est absent ou vide. */
    private static String text(JsonNode node, String field) {
        String value = node.path(field).asText(null);
        return value == null || value.isBlank() ? null : value;
    }

    private static Instant parseInstant(String value) {
        try {
            return value == null ? null : Instant.parse(value);
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

}
