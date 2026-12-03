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
import org.springframework.http.HttpStatusCode;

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
            return fetchAndStore(pageId, cached);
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

    private SummaryResponse fetchAndStore(long pageId, Optional<Article> cached) {
        if (cached.isPresent()) {
            Article known = cached.get();
            Optional<JsonNode> summary = fetchSummary(known.getTitle());
            if (summary.isPresent() && summary.get().path("pageid").asLong() == pageId) {
                return store(pageId, known.isDisambiguation(), summary.get());
            }
        }
        WikiPage page = verificationService.verify(pageId);
        JsonNode summary = fetchSummary(page.title())
                .orElseThrow(() -> new ArticleNotFoundException(pageId));
        return store(pageId, page.disambiguation(), summary);
    }

    private SummaryResponse store(long pageId, boolean disambiguation, JsonNode summary) {
        Article article = articleRepository.findById(pageId)
                .orElseThrow(() -> new ArticleNotFoundException(pageId));
        article.markAsDisambiguation(disambiguation || "disambiguation".equals(summary.path("type").asText()));
        article.applySummary(
                text(summary, "description"),
                text(summary, "extract"),
                WikimediaUrls.safe(text(summary.path("thumbnail"), "source")),
                WikimediaUrls.safe(text(summary.path("content_urls").path("desktop"), "page")),
                parseInstant(text(summary, "timestamp")),
                Instant.now());
        return toResponse(articleRepository.save(article), false);
    }

    private Optional<JsonNode> fetchSummary(String title) {
        ResponseEntity<String> response = wikipediaClient.get(summaryUrl, title);
        HttpStatusCode status = response.getStatusCode();
        if (status.value() == 404) {
            return Optional.empty();
        }
        if (!status.is2xxSuccessful()) {
            throw new IllegalStateException("Requête refusée par Wikipédia : " + status);
        }
        try {
            return Optional.of(objectMapper.readTree(response.getBody()));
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

    /** Les liens sont revérifiés à la sortie aussi : le cache peut contenir des valeurs écrites avant ce contrôle. */
    private static SummaryResponse toResponse(Article article, boolean fromCache) {
        return new SummaryResponse(article.getPageId(), article.getTitle(), article.getDescription(),
                article.getExtract(), WikimediaUrls.safe(article.getThumbnailUrl()),
                WikimediaUrls.safe(article.getWikipediaUrl()), article.isDisambiguation(), fromCache);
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
