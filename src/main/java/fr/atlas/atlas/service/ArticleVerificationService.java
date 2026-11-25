package fr.atlas.atlas.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fr.atlas.atlas.client.WikiPage;
import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.exception.ArticleNotFoundException;
import fr.atlas.atlas.exception.DisambiguationPageException;
import fr.atlas.atlas.exception.InvalidRequestException;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
import fr.atlas.atlas.persistence.entity.Redirect;
import fr.atlas.atlas.persistence.repository.ArticleBatchRepository.DiscoveredArticle;
import fr.atlas.atlas.persistence.repository.ArticleRepository;
import fr.atlas.atlas.persistence.repository.RedirectRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatusCode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

@Service
public class ArticleVerificationService {

    private static final String VERIFY_BY_ID = "?action=query&pageids={pageId}&redirects=1"
            + "&prop=info|pageprops&ppprop=disambiguation&format=json&formatversion=2";

    private static final String VERIFY_BY_TITLE = "?action=query&titles={title}&redirects=1"
            + "&prop=info|pageprops&ppprop=disambiguation&format=json&formatversion=2";

    private static final Duration CACHE_TTL = Duration.ofDays(30);

    private final WikipediaClient wikipediaClient;
    private final ObjectMapper objectMapper;
    private final ArticleRepository articleRepository;
    private final RedirectRepository redirectRepository;

    public ArticleVerificationService(WikipediaClient wikipediaClient, ObjectMapper objectMapper,
                                      ArticleRepository articleRepository, RedirectRepository redirectRepository) {
        this.wikipediaClient = wikipediaClient;
        this.objectMapper = objectMapper;
        this.articleRepository = articleRepository;
        this.redirectRepository = redirectRepository;
    }

    public WikiPage verify(long pageId) {
        return resolve(fetch(VERIFY_BY_ID, pageId), () -> new ArticleNotFoundException(pageId));
    }

    public WikiPage verifyTitle(String title) {
        if (title == null || title.isBlank() || title.contains("|")) {
            throw new InvalidRequestException("Titre d'article invalide : « " + title + " ».");
        }
        return cachedRedirect(title)
                .orElseGet(() -> resolve(fetch(VERIFY_BY_TITLE, title), () -> new ArticleNotFoundException(title)));
    }

    public WikiPage requireExplorable(long pageId) {
        WikiPage article = verify(pageId);
        if (article.disambiguation()) {
            throw new DisambiguationPageException(article.pageId());
        }
        return article;
    }

    private WikiPage resolve(JsonNode root, Supplier<ArticleNotFoundException> notFound) {
        JsonNode query = root.path("query");
        JsonNode page = query.path("pages").path(0);

        if (page.isMissingNode() || page.has("missing") || page.has("invalid")) {
            throw notFound.get();
        }

        WikiPage article = new WikiPage(
                page.path("pageid").asLong(),
                page.path("title").asText(),
                page.path("pageprops").has("disambiguation"));
        remember(article, query.path("redirects"));
        return article;
    }

    private Optional<WikiPage> cachedRedirect(String title) {
        Instant oldestValid = Instant.now().minus(CACHE_TTL);
        return redirectRepository.findById(title)
                .filter(redirect -> redirect.getFetchedAt().isAfter(oldestValid))
                .flatMap(redirect -> articleRepository.findById(redirect.getToPageId()))
                .map(article -> new WikiPage(article.getPageId(), article.getTitle(), article.isDisambiguation()));
    }

    private void remember(WikiPage article, JsonNode redirects) {
        articleRepository.upsertAll(List.of(
                new DiscoveredArticle(article.pageId(), article.title(), article.disambiguation())));

        Instant now = Instant.now();
        for (JsonNode redirect : redirects) {
            String from = redirect.path("from").asText();
            Redirect saved = redirectRepository.findById(from)
                    .orElseGet(() -> new Redirect(from, article.pageId(), now));
            saved.redirectTo(article.pageId(), now);
            redirectRepository.save(saved);
        }
    }

    private JsonNode fetch(String uri, Object... variables) {
        ResponseEntity<String> response = wikipediaClient.get(uri, variables);
        HttpStatusCode status = response.getStatusCode();
        if (status.is5xxServerError() || status.value() == 429) {
            throw new WikipediaUnavailableException(new IllegalStateException("Erreur HTTP Wikipédia : " + status));
        }
        if (!status.is2xxSuccessful()) {
            throw new IllegalStateException("Requête refusée par Wikipédia : " + status);
        }
        try {
            JsonNode root = objectMapper.readTree(response.getBody());
            if (root.has("error")) {
                throw new WikipediaUnavailableException(
                        new IllegalStateException("Erreur MediaWiki : " + root.path("error").path("code").asText()));
            }
            return root;
        } catch (JsonProcessingException exception) {
            throw new WikipediaUnavailableException(exception);
        }
    }

}