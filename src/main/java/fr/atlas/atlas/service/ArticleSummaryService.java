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

    /** Durée pendant laquelle un résumé en cache est considéré comme à jour. */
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
     * Le résumé d'un article, depuis le cache ou depuis Wikipédia.
     *
     * <p>Précondition : {@code pageId} est strictement positif.
     *
     * <p>Postconditions :
     * <ul>
     *   <li>{@code fromCache} vaut vrai si le résumé n'a pas été demandé à Wikipédia, ou si Wikipédia n'a pas répondu
     *   et qu'un ancien résumé utilisable était en cache ;</li>
     *   <li>après un appel réussi à Wikipédia, le résumé et sa date de récupération sont enregistrés en base ;</li>
     *   <li>{@code disambiguation} est vrai si Wikipédia signale une page d'homonymie, par ses propriétés ou par le
     *   type du résumé.</li>
     * </ul>
     *
     * @param pageId identifiant Wikipédia de l'article
     * @return le résumé de l'article
     * @throws ArticleNotFoundException      si l'article n'existe pas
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

    /**
     * Résumé à partir d'un titre ; les redirections sont suivies (« USA » → États-Unis).
     *
     * @param title titre exact de l'article ou d'une redirection
     * @return le résumé de l'article cible ; voir {@link #getSummary(long)}
     * @throws fr.atlas.atlas.exception.InvalidRequestException si le titre est vide ou contient {@code |}
     * @throws ArticleNotFoundException                         si aucun article ne porte ce titre
     */
    public SummaryResponse getSummaryByTitle(String title) {
        return getSummary(verificationService.verifyTitle(title).pageId());
    }

    /**
     * Demande le résumé à Wikipédia, puis l'enregistre.
     *
     * <p>Si l'article est déjà en base, son titre est utilisé directement : un seul appel à Wikipédia au lieu de
     * deux. Si ce titre ne mène plus au même article (renommage), on revérifie l'identifiant d'abord.
     */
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

    /**
     * Enregistre le résumé dans la ligne de l'article.
     *
     * <p>Précondition : l'article existe en base (créé lors de sa vérification).
     */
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

    /**
     * Appelle {@code page/summary} de l'API REST de Wikipédia.
     *
     * @return le JSON du résumé ; vide si Wikipédia répond 404
     * @throws IllegalStateException         sur une autre réponse 4xx : c'est alors un bug de notre côté
     * @throws WikipediaUnavailableException si la réponse est illisible
     */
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

    /** Vrai si l'article a au moins une introduction ou une description à afficher. */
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

    /** Date ISO-8601 de Wikipédia, ou {@code null} si elle est absente ou illisible. */
    private static Instant parseInstant(String value) {
        try {
            return value == null ? null : Instant.parse(value);
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

}
