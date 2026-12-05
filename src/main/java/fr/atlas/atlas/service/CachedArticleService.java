package fr.atlas.atlas.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fr.atlas.atlas.client.WikiPage;
import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.dto.ArticleRef;
import fr.atlas.atlas.dto.LinkDto;
import fr.atlas.atlas.dto.LinksResponse;
import fr.atlas.atlas.dto.SummaryResponse;
import fr.atlas.atlas.exception.ArticleNotFoundException;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.entity.Redirect;
import fr.atlas.atlas.persistence.repository.ArticleBatchRepository.DiscoveredArticle;
import fr.atlas.atlas.persistence.repository.ArticleRepository;
import fr.atlas.atlas.persistence.repository.LinkRepository;
import fr.atlas.atlas.persistence.repository.RedirectRepository;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Liens et résumés des articles, avec un cache PostgreSQL devant Wikipédia : ce service joue le rôle de
 * <em>proxy</em> entre l'application et l'API MediaWiki.
 *
 * <p>Pour les liens d'un article :
 * <ol>
 *   <li>en cache depuis moins de {@link #CACHE_TTL} : réponse directe, sans appel à Wikipédia ;</li>
 *   <li>sinon : récupération de tous les liens sur Wikipédia (avec pagination), puis mise à jour du cache ;</li>
 *   <li>si Wikipédia ne répond pas mais qu'une ancienne version est en cache : on la renvoie quand même, signalée
 *   par {@code fromCache = true}.</li>
 * </ol>
 *
 * <p>Les appels à Wikipédia se font hors transaction : seule l'écriture du cache est transactionnelle, pour ne pas
 * bloquer une connexion à la base pendant plusieurs secondes.
 */
@Service
public class CachedArticleService implements ArticleService {

	/** Durée pendant laquelle les liens en cache sont considérés comme à jour. */
	private static final Duration CACHE_TTL = Duration.ofDays(30);
	private static final String LINKS_QUERY = "?action=query&generator=links&pageids={pageId}"
			+ "&gplnamespace=0&gpllimit=max&redirects=1&prop=pageprops"
			+ "&ppprop=disambiguation&format=json&formatversion=2";
	private static final String CONTINUED_LINKS_QUERY = LINKS_QUERY
			+ "&gplcontinue={gplcontinue}&continue={continue}";

	private final ArticleSummaryService summaryService;
	private final ArticleVerificationService verificationService;
	private final WikipediaClient wikipediaClient;
	private final ObjectMapper objectMapper;
	private final ArticleRepository articleRepository;
	private final LinkRepository linkRepository;
	private final RedirectRepository redirectRepository;
	private final TransactionTemplate transactionTemplate;

	public CachedArticleService(ArticleSummaryService summaryService,
			ArticleVerificationService verificationService, WikipediaClient wikipediaClient,
			ObjectMapper objectMapper, ArticleRepository articleRepository,
			LinkRepository linkRepository, RedirectRepository redirectRepository, TransactionTemplate transactionTemplate) {
		this.summaryService = summaryService;
		this.verificationService = verificationService;
		this.wikipediaClient = wikipediaClient;
		this.objectMapper = objectMapper;
		this.articleRepository = articleRepository;
		this.linkRepository = linkRepository;
		this.redirectRepository = redirectRepository;
		this.transactionTemplate = transactionTemplate;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>Postcondition supplémentaire : {@code fromCache} vaut vrai si aucun appel de liens à Wikipédia n'a abouti,
	 * et {@code fetchedAt} donne alors l'âge des données renvoyées.
	 */
	@Override
	public LinksResponse getLinks(long pageId) {
		WikiPage verified = verificationService.requireExplorable(pageId);
		long resolvedPageId = verified.pageId();
		Article source = articleRepository.findById(resolvedPageId)
				.orElseThrow(() -> new ArticleNotFoundException(pageId));

		if (hasFreshLinks(source)) {
			return cachedResponse(source);
		}

		try {
			LinkSnapshot snapshot = fetchLinks(resolvedPageId);
			transactionTemplate.executeWithoutResult(status -> synchronizeCache(source, snapshot));
			return response(source, loadTargets(resolvedPageId), false);
		} catch (WikipediaUnavailableException exception) {
			if (source.getLinksFetchedAt() != null) {
				return cachedResponse(source);
			}
			throw exception;
		}
	}

	/** {@inheritDoc} Délégué à {@link ArticleSummaryService}. */
	@Override
	public SummaryResponse getSummary(long pageId) {
		return summaryService.getSummary(pageId);
	}

	/** Vrai si les liens de l'article ont été récupérés il y a moins de {@link #CACHE_TTL}. */
	private boolean hasFreshLinks(Article article) {
		return article.getLinksFetchedAt() != null
				&& article.getLinksFetchedAt().plus(CACHE_TTL).isAfter(Instant.now());
	}

	private LinksResponse cachedResponse(Article source) {
		return response(source, loadTargets(source.getPageId()), true);
	}

	private List<Article> loadTargets(long sourcePageId) {
		return articleRepository.findLinkTargets(sourcePageId);
	}

	private LinksResponse response(Article source, List<Article> targets, boolean fromCache) {
		List<LinkDto> links = targets.stream()
				.map(article -> new LinkDto(article.getPageId(), article.getTitle(), article.isDisambiguation()))
				.toList();
		return new LinksResponse(new ArticleRef(source.getPageId(), source.getTitle()), links,
				links.size(), fromCache, source.getLinksFetchedAt());
	}

	/**
	 * Récupère tous les liens d'un article sur Wikipédia, page de résultats après page de résultats, sans rien
	 * écrire en base.
	 *
	 * <p>Postconditions :
	 * <ul>
	 *   <li>les articles inexistants (liens rouges) et invalides sont écartés ;</li>
	 *   <li>chaque article apparaît une seule fois, même s'il revient sur plusieurs pages de résultats ;</li>
	 *   <li>les redirections rencontrées sont renvoyées à part (titre d'origine → titre cible).</li>
	 * </ul>
	 *
	 * @throws WikipediaUnavailableException si Wikipédia ne répond pas, renvoie une erreur MediaWiki, une réponse
	 *                                       illisible, ou deux fois le même curseur de pagination (boucle infinie),
	 *                                       ou refuse la requête (4xx)
	 */
	private LinkSnapshot fetchLinks(long pageId) {
		Map<Long, DiscoveredArticle> discovered = new LinkedHashMap<>();
		Map<String, String> redirects = new LinkedHashMap<>();
		Set<String> continuationKeys = new LinkedHashSet<>();
		String gplcontinue = null;
		String continuation = null;

		do {
			ResponseEntity<String> response = gplcontinue == null
					? wikipediaClient.get(LINKS_QUERY, pageId)
					: wikipediaClient.get(CONTINUED_LINKS_QUERY, pageId, gplcontinue, continuation);
			JsonNode root = parseSuccessfulResponse(response);
			JsonNode pages = root.path("query").path("pages");
			for (JsonNode page : pageNodes(pages)) {
				if (page.has("missing") || page.has("invalid")) {
					continue;
				}
				long targetPageId = page.path("pageid").asLong(0);
				String title = page.path("title").asText();
				if (targetPageId <= 0 || title.isBlank()) {
					continue;
				}
				boolean disambiguation = page.path("pageprops").has("disambiguation");
				discovered.put(targetPageId, new DiscoveredArticle(targetPageId, title, disambiguation));
			}
			for (JsonNode redirect : root.path("query").path("redirects")) {
				String from = redirect.path("from").asText();
				String to = redirect.path("to").asText();
				if (!from.isBlank() && !to.isBlank()) {
					redirects.put(from, to);
				}
			}

			JsonNode next = root.path("continue");
			gplcontinue = next.path("gplcontinue").asText(null);
			continuation = next.path("continue").asText(null);
			if (gplcontinue != null || continuation != null) {
				String key = String.valueOf(gplcontinue) + "\u0000" + continuation;
				if (!continuationKeys.add(key)) {
					throw new WikipediaUnavailableException(new IllegalStateException(
							"Wikipédia a renvoyé un curseur de pagination répété."));
				}
			}
		} while (gplcontinue != null || continuation != null);

		return new LinkSnapshot(List.copyOf(discovered.values()), redirects);
	}

	/**
	 * Lit le JSON d'une réponse MediaWiki réussie. MediaWiki peut signaler une erreur avec un statut 200 : le champ
	 * {@code error} est donc vérifié aussi. Un refus (4xx) est traité comme une indisponibilité : le cache prend le
	 * relais s'il existe, et la cause reste dans les logs.
	 */
	private JsonNode parseSuccessfulResponse(ResponseEntity<String> response) {
		HttpStatusCode status = response.getStatusCode();
		if (!status.is2xxSuccessful()) {
			throw new WikipediaUnavailableException(
					new IllegalStateException("Requête refusée par Wikipédia : " + status));
		}
		try {
			JsonNode root = objectMapper.readTree(response.getBody());
			if (root.has("error")) {
				throw new WikipediaUnavailableException(new IllegalStateException(
						"Erreur MediaWiki : " + root.path("error").path("code").asText()));
			}
			return root;
		} catch (JsonProcessingException exception) {
			throw new WikipediaUnavailableException(exception);
		}
	}

	/** Les pages d'une réponse, qu'elles arrivent en tableau ({@code formatversion=2}) ou en objet. */
	private static List<JsonNode> pageNodes(JsonNode pages) {
		List<JsonNode> result = new ArrayList<>();
		if (pages.isArray()) {
			pages.forEach(result::add);
		} else if (pages.isObject()) {
			pages.elements().forEachRemaining(result::add);
		}
		return result;
	}

	/**
	 * Remplace en base les liens de {@code source} par ceux de {@code snapshot}. Appelé dans une transaction : en
	 * cas d'erreur, l'ancien cache reste intact.
	 *
	 * <p>Postconditions :
	 * <ul>
	 *   <li>chaque article cité existe dans la table {@code article} (créé ou mis à jour) ;</li>
	 *   <li>les liens de {@code source} sont exactement ceux du snapshot, sans lien vers elle-même ;</li>
	 *   <li>chaque redirection dont la cible est connue est enregistrée ;</li>
	 *   <li>la date de récupération des liens de {@code source} vaut maintenant, en base et dans {@code source} ;</li>
	 *   <li>les autres colonnes de l'article (résumé, titre) ne sont pas modifiées.</li>
	 * </ul>
	 */
	private void synchronizeCache(Article source, LinkSnapshot snapshot) {
		List<DiscoveredArticle> targets = snapshot.articles().stream()
				.filter(article -> article.pageId() != source.getPageId())
				.toList();
		articleRepository.upsertAll(targets);
		Map<String, Long> pageIdsByTitle = new LinkedHashMap<>();
		for (DiscoveredArticle article : snapshot.articles()) {
			pageIdsByTitle.put(article.title(), article.pageId());
		}
		pageIdsByTitle.put(source.getTitle(), source.getPageId());
		Instant now = Instant.now();
		for (Map.Entry<String, String> redirect : snapshot.redirects().entrySet()) {
			Long targetPageId = pageIdsByTitle.get(redirect.getValue());
			if (targetPageId == null) {
				targetPageId = articleRepository.findByTitle(redirect.getValue())
						.map(Article::getPageId).orElse(null);
			}
			if (targetPageId == null) {
				continue;
			}
			long resolvedTargetPageId = targetPageId;
			Redirect saved = redirectRepository.findById(redirect.getKey())
					.orElseGet(() -> new Redirect(redirect.getKey(), resolvedTargetPageId, now));
			saved.redirectTo(resolvedTargetPageId, now);
			redirectRepository.save(saved);
		}

		linkRepository.deleteAllBySourcePageId(source.getPageId());
		linkRepository.insertIgnoringDuplicates(source.getPageId(), targets.stream()
				.map(DiscoveredArticle::pageId).toList());
		// L'article est relu ici : la copie lue avant l'appel à Wikipédia est ancienne, et l'enregistrer écraserait
		// un résumé mis en cache entre-temps par une autre requête (le panneau s'ouvre pendant l'exploration).
		Article current = articleRepository.findById(source.getPageId())
				.orElseThrow(() -> new ArticleNotFoundException(source.getPageId()));
		current.markLinksFetched(now);
		articleRepository.saveAndFlush(current);
		source.markLinksFetched(now);
	}

	/**
	 * Les liens d'un article tels que Wikipédia les a renvoyés, avant leur écriture en base.
	 *
	 * @param articles  articles cités, sans doublon
	 * @param redirects redirections rencontrées : titre d'origine → titre cible
	 */
	private record LinkSnapshot(List<DiscoveredArticle> articles, Map<String, String> redirects) {
	}
}
