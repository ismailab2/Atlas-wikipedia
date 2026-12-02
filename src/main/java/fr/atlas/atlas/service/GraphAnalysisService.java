package fr.atlas.atlas.service;

import fr.atlas.atlas.dto.ArticleRef;
import fr.atlas.atlas.dto.CommunitiesRequest;
import fr.atlas.atlas.dto.CommunitiesResponse;
import fr.atlas.atlas.dto.Community;
import fr.atlas.atlas.dto.PathRequest;
import fr.atlas.atlas.dto.PathResponse;
import fr.atlas.atlas.exception.InvalidRequestException;
import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.repository.ArticleRepository;
import fr.atlas.atlas.service.algos.Graph;
import fr.atlas.atlas.service.algos.GraphAlgorithms;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Analyses du graphe exploré : le graphe est reconstruit à partir des liens en cache, puis confié aux algorithmes
 * Java purs de {@link GraphAlgorithms}. Aucun appel à Wikipédia.
 */
@Service
public class GraphAnalysisService implements AnalysisService {

	private final ExploredGraphLoader graphLoader;
	private final GraphAlgorithms algorithms;
	private final ArticleRepository articleRepository;

	public GraphAnalysisService(ExploredGraphLoader graphLoader, GraphAlgorithms algorithms,
			ArticleRepository articleRepository) {
		this.graphLoader = graphLoader;
		this.algorithms = algorithms;
		this.articleRepository = articleRepository;
	}

	/**
	 * Plus court chemin orienté entre deux articles du graphe exploré.
	 *
	 * <p>Précondition : la requête a été validée ({@code from}, {@code to} non nuls, {@code explored} non vide).
	 *
	 * <p>Postconditions :
	 * <ul>
	 *   <li>si un chemin existe, la réponse donne chaque étape avec son titre, et {@code length} vaut le nombre
	 *   d'arcs ;</li>
	 *   <li>sinon, {@code found} est faux et un message explique que le chemin peut exister hors du graphe
	 *   exploré.</li>
	 * </ul>
	 *
	 * @throws InvalidRequestException si le départ ou l'arrivée n'est ni exploré ni cité par un article exploré
	 */
	@Override
	public PathResponse shortestPath(PathRequest request) {
		Graph graph = graphLoader.load(request.explored());
		requireInGraph(graph, request.from(), "de départ");
		requireInGraph(graph, request.to(), "d'arrivée");
		return algorithms.shortestPath(graph, request.from(), request.to())
				.map(path -> PathResponse.found(withTitles(path)))
				.orElseGet(PathResponse::notFound);
	}

	/**
	 * Communautés du graphe exploré : articles explorés et articles qu'ils citent.
	 *
	 * <p>Précondition : la requête a été validée ({@code explored} non vide).
	 *
	 * <p>Postconditions :
	 * <ul>
	 *   <li>chaque article du graphe exploré apparaît dans exactement une communauté ;</li>
	 *   <li>les communautés sont numérotées à partir de 1, de la plus grande à la plus petite ;</li>
	 *   <li>{@code communityCount} vaut le nombre de communautés renvoyées.</li>
	 * </ul>
	 */
	@Override
	public CommunitiesResponse communities(CommunitiesRequest request) {
		Graph graph = graphLoader.load(request.explored());
		List<Set<Long>> groups = algorithms.communities(graph);
		List<Community> communities = IntStream.range(0, groups.size())
				.mapToObj(index -> new Community(index + 1, List.copyOf(groups.get(index))))
				.toList();
		return new CommunitiesResponse(algorithms.communitiesMethod(), communities.size(), communities);
	}

	private static void requireInGraph(Graph graph, long pageId, String role) {
		if (!graph.contains(pageId)) {
			throw new InvalidRequestException(
					"L'article " + role + " (" + pageId + ") n'est pas dans le graphe exploré.");
		}
	}

	/**
	 * Associe à chaque étape du chemin son titre en cache. Chaque nœud du graphe vient d'un lien en cache, et la clé
	 * étrangère de la table {@code link} garantit que l'article cité existe : un titre manquant est donc un bug.
	 */
	private List<ArticleRef> withTitles(List<Long> path) {
		Map<Long, String> titles = articleRepository.findAllById(path).stream()
				.collect(Collectors.toMap(Article::getPageId, Article::getTitle));
		return path.stream()
				.map(pageId -> new ArticleRef(pageId, titleOf(titles, pageId)))
				.toList();
	}

	private static String titleOf(Map<Long, String> titles, long pageId) {
		String title = titles.get(pageId);
		if (title == null) {
			throw new IllegalStateException("Article " + pageId + " présent dans le graphe mais absent du cache.");
		}
		return title;
	}

}
