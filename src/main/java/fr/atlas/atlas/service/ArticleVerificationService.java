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
import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.entity.Redirect;
import fr.atlas.atlas.persistence.repository.ArticleBatchRepository.DiscoveredArticle;
import fr.atlas.atlas.persistence.repository.ArticleRepository;
import fr.atlas.atlas.persistence.repository.RedirectRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatusCode;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Vérifie qu'un article existe sur Wikipédia et donne son identité à jour : identifiant, titre canonique et statut
 * de page d'homonymie. Les redirections sont suivies et mémorisées.
 *
 * <p>Une identité en cache depuis moins de {@link #CACHE_TTL} est réutilisée sans appel à Wikipédia. Si Wikipédia
 * ne répond pas, une identité plus ancienne est acceptée.
 *
 * <p>Les appels à Wikipédia se font hors transaction : seule l'écriture en base est transactionnelle, pour ne pas
 * bloquer une connexion à la base pendant l'appel.
 */
@Service
public class ArticleVerificationService {

    private static final String VERIFY_BY_ID = "?action=query&pageids={pageId}&redirects=1"
            + "&prop=info|pageprops&ppprop=disambiguation&format=json&formatversion=2";

    private static final String VERIFY_BY_TITLE = "?action=query&titles={title}&redirects=1"
            + "&prop=info|pageprops&ppprop=disambiguation&format=json&formatversion=2";

    /** Durée pendant laquelle l'identité d'un article ou une redirection en cache est considérée comme à jour. */
    private static final Duration CACHE_TTL = Duration.ofDays(30);

    private final WikipediaClient wikipediaClient;
    private final ObjectMapper objectMapper;
    private final ArticleRepository articleRepository;
    private final RedirectRepository redirectRepository;
    private final TransactionTemplate transactionTemplate;

    public ArticleVerificationService(WikipediaClient wikipediaClient, ObjectMapper objectMapper,
                                      ArticleRepository articleRepository, RedirectRepository redirectRepository,
                                      TransactionTemplate transactionTemplate) {
        this.wikipediaClient = wikipediaClient;
        this.objectMapper = objectMapper;
        this.articleRepository = articleRepository;
        this.redirectRepository = redirectRepository;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * Identité d'un article à partir de son identifiant.
     *
     * <p>Précondition : {@code pageId} est strictement positif.
     *
     * <p>Postconditions :
     * <ul>
     *   <li>si {@code pageId} est une redirection, c'est l'article cible qui est renvoyé ;</li>
     *   <li>après un appel à Wikipédia, l'article est en base, ainsi que les redirections suivies.</li>
     * </ul>
     *
     * @param pageId identifiant Wikipédia
     * @return l'identité de l'article
     * @throws ArticleNotFoundException      si l'article n'existe pas ou est invalide
     * @throws WikipediaUnavailableException si Wikipédia ne répond pas et que l'article n'est pas en cache
     */
    public WikiPage verify(long pageId) {
        Optional<Article> cached = articleRepository.findById(pageId);
        if (cached.filter(this::hasFreshArticleData).isPresent()) {
            return toWikiPage(cached.orElseThrow());
        }
        try {
            return resolve(fetch(VERIFY_BY_ID, pageId), () -> new ArticleNotFoundException(pageId));
        } catch (WikipediaUnavailableException exception) {
            return cached.map(ArticleVerificationService::toWikiPage).orElseThrow(() -> exception);
        }
    }

    /**
     * Identité d'un article à partir de son titre exact, en suivant les redirections (« USA » → États-Unis).
     *
     * <p>Précondition : {@code title} n'est ni vide ni nul, et ne contient pas {@code |} (séparateur de titres de
     * l'API MediaWiki, qui ferait chercher plusieurs articles à la fois).
     *
     * <p>Postcondition : après un appel à Wikipédia, l'article est en base, ainsi que la redirection suivie.
     *
     * @param title titre saisi par l'utilisateur
     * @return l'identité de l'article cible
     * @throws InvalidRequestException       si le titre ne respecte pas la précondition
     * @throws ArticleNotFoundException      si aucun article ne porte ce titre
     * @throws WikipediaUnavailableException si Wikipédia ne répond pas et que le titre n'est pas en cache
     */
    public WikiPage verifyTitle(String title) {
        if (title == null || title.isBlank() || title.contains("|")) {
            throw new InvalidRequestException("Titre d'article invalide : « " + title + " ».");
        }
        Optional<WikiPage> cachedArticle = articleRepository.findByTitle(title)
                .filter(this::hasFreshArticleData)
                .map(ArticleVerificationService::toWikiPage);
        if (cachedArticle.isPresent()) {
            return cachedArticle.orElseThrow();
        }
        Optional<WikiPage> cachedRedirect = cachedRedirect(title);
        if (cachedRedirect.isPresent()) {
            return verify(cachedRedirect.orElseThrow().pageId());
        }
        return resolve(fetch(VERIFY_BY_TITLE, title), () -> new ArticleNotFoundException(title));
    }

    /**
     * Comme {@link #verify(long)}, mais refuse une page d'homonymie : ses liens ne mènent qu'à d'autres sens du
     * même mot, ce qui n'a pas d'intérêt à explorer.
     *
     * <p>Postcondition : l'article renvoyé n'est pas une page d'homonymie.
     *
     * @param pageId identifiant Wikipédia
     * @return l'identité de l'article, prêt à être exploré
     * @throws DisambiguationPageException si c'est une page d'homonymie
     * @throws ArticleNotFoundException    si l'article n'existe pas
     */
    public WikiPage requireExplorable(long pageId) {
        WikiPage article = verify(pageId);
        if (article.disambiguation()) {
            throw new DisambiguationPageException(article.pageId());
        }
        return article;
    }

    /**
     * Lit la page renvoyée par Wikipédia et mémorise l'article et ses redirections.
     *
     * @throws ArticleNotFoundException celle fournie par {@code notFound}, si la page est absente ou invalide
     */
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

    /** L'article cible d'une redirection en cache et encore à jour, s'il est lui-même en base. */
    private Optional<WikiPage> cachedRedirect(String title) {
        Instant now = Instant.now();
        return redirectRepository.findById(title)
                .filter(redirect -> redirect.getFetchedAt().plus(CACHE_TTL).isAfter(now))
                .flatMap(redirect -> articleRepository.findById(redirect.getToPageId()))
                .map(article -> new WikiPage(article.getPageId(), article.getTitle(), article.isDisambiguation()));
    }

    private boolean hasFreshArticleData(Article article) {
        return article.hasFreshArticleData(Instant.now(), CACHE_TTL);
    }

    private static WikiPage toWikiPage(Article article) {
        return new WikiPage(article.getPageId(), article.getTitle(), article.isDisambiguation());
    }

    /**
     * Enregistre l'article (création ou mise à jour) et fait pointer chaque redirection suivie vers lui.
     *
     * <p>Postconditions : l'article est en base, et chaque titre de {@code redirects} redirige vers lui. Les deux
     * sont écrits dans une même transaction.
     */
    private void remember(WikiPage article, JsonNode redirects) {
        transactionTemplate.executeWithoutResult(status -> {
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
        });
    }

    /**
     * Appelle l'API MediaWiki et lit le JSON de la réponse. MediaWiki peut signaler une erreur avec un statut 200 :
     * le champ {@code error} est donc vérifié aussi.
     *
     * @throws WikipediaUnavailableException sur un refus (4xx), une erreur MediaWiki ou une réponse illisible
     */
    private JsonNode fetch(String uri, Object... variables) {
        ResponseEntity<String> response = wikipediaClient.get(uri, variables);
        HttpStatusCode status = response.getStatusCode();
        if (!status.is2xxSuccessful()) {
            throw new WikipediaUnavailableException(
                    new IllegalStateException("Requête refusée par Wikipédia : " + status));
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
