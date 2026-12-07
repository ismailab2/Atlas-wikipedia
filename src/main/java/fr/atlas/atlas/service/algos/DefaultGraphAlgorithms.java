package fr.atlas.atlas.service.algos;

import org.jgrapht.alg.clustering.LabelPropagationClustering;
import org.jgrapht.graph.DefaultEdge;
import org.jgrapht.graph.SimpleGraph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Algorithmes sur le graphe exploré. Java pur : aucune dépendance à Spring ni à la base (ADR-06) ; seule la
 * bibliothèque JGraphT est utilisée, pour les communautés.
 *
 * <p>Les résultats sont déterministes : le même graphe donne toujours le même chemin et les mêmes communautés. Les
 * nœuds sont parcourus dans l'ordre croissant de leur {@code pageId}, et le hasard de Label Propagation part d'une
 * graine fixe.
 */
public final class DefaultGraphAlgorithms implements GraphAlgorithms {

	/** Graine du hasard de Label Propagation : fixe, pour que l'affichage ne change pas d'un appel à l'autre. */
	private static final long COMMUNITIES_SEED = 42L;

	/** Garde-fou : Label Propagation converge en général en quelques tours, mais rien ne le garantit. */
	private static final int COMMUNITIES_MAX_ITERATIONS = 100;

	/**
	 * Plus court chemin orienté en nombre d'arcs, par un parcours en largeur (BFS) depuis {@code from}.
	 *
	 * <p>Le parcours en largeur visite les nœuds par distance croissante au départ : le premier passage par
	 * {@code to} donne donc un plus court chemin. Complexité : O(n + m), avec n nœuds et m arcs.
	 *
	 * <p>Préconditions : {@code graph} n'est pas nul, et {@code from} et {@code to} sont des nœuds du graphe.
	 *
	 * <p>Postconditions, quand un chemin est trouvé :
	 * <ul>
	 *   <li>la liste commence par {@code from} et finit par {@code to} ;</li>
	 *   <li>deux éléments consécutifs {@code a, b} vérifient {@code graph.successors(a).contains(b)} ;</li>
	 *   <li>aucun chemin de {@code from} à {@code to} n'a moins d'arcs ;</li>
	 *   <li>si {@code from == to}, le chemin est {@code [from]}, de longueur 0.</li>
	 * </ul>
	 *
	 * @param graph graphe dans lequel chercher
	 * @param from  article de départ
	 * @param to    article d'arrivée
	 * @return le chemin, départ et arrivée compris ; vide si {@code to} n'est pas atteignable depuis {@code from}
	 * @throws IllegalArgumentException si {@code from} ou {@code to} n'est pas un nœud du graphe
	 */
	@Override
	public Optional<List<Long>> shortestPath(Graph graph, long from, long to) {
		requireNode(graph, from);
		requireNode(graph, to);
		if (from == to) {
			return Optional.of(List.of(from));
		}

		// Pour chaque nœud atteint, le nœud par lequel on l'a atteint : sert à reconstruire le chemin à la fin.
		Map<Long, Long> previous = new HashMap<>();
		previous.put(from, from);
		Queue<Long> queue = new ArrayDeque<>();
		queue.add(from);

		while (!queue.isEmpty()) {
			long current = queue.remove();
			for (long next : sorted(graph.successors(current))) {
				if (previous.containsKey(next)) {
					continue;
				}
				previous.put(next, current);
				if (next == to) {
					return Optional.of(rebuildPath(previous, from, to));
				}
				queue.add(next);
			}
		}
		return Optional.empty();
	}

	/**
	 * Communautés du graphe, en deux temps.
	 *
	 * <ol>
	 *   <li><b>Articles explorés</b> (nœuds qui ont des liens sortants, plus les nœuds isolés) : Label Propagation
	 *   (Raghavan et al., 2007), implémenté par JGraphT, sur les liens directs entre eux. Chaque article part avec sa
	 *   propre étiquette, puis adopte à chaque tour l'étiquette la plus fréquente parmi ses voisins, jusqu'à ce que
	 *   plus rien ne change. Le sens des liens n'a pas d'importance : le graphe est traité comme non orienté.</li>
	 *   <li><b>Feuilles</b> (articles cités mais pas explorés) : chacune rejoint la communauté de l'article qui la
	 *   cite ; s'ils sont plusieurs, la communauté majoritaire parmi eux, et à égalité celle qui contient le plus
	 *   petit {@code pageId}.</li>
	 * </ol>
	 *
	 * <p>Les feuilles sont écartées de la première étape volontairement : chaque article exploré cite des centaines
	 * de feuilles, qui noieraient les quelques liens entre articles explorés. Chaque article finirait seul dans sa
	 * communauté.
	 *
	 * <p>Précondition : {@code graph} n'est pas nul.
	 *
	 * <p>Postconditions :
	 * <ul>
	 *   <li>chaque nœud du graphe appartient à exactement une communauté (partition) ;</li>
	 *   <li>aucune communauté n'est vide ;</li>
	 *   <li>une feuille est dans la communauté d'au moins un des articles qui la citent ;</li>
	 *   <li>les communautés sont triées par taille décroissante, puis par plus petit {@code pageId} ;</li>
	 *   <li>le même graphe donne toujours le même résultat.</li>
	 * </ul>
	 *
	 * @param graph graphe à découper
	 * @return les communautés, chacune triée par {@code pageId} croissant ; vide si le graphe n'a aucun nœud
	 */
	@Override
	public List<Set<Long>> communities(Graph graph) {
		Map<Long, List<Long>> citers = citersByNode(graph);
		List<Long> core = new ArrayList<>();
		List<Long> leaves = new ArrayList<>();
		for (long node : sorted(graph.nodes())) {
			if (graph.successors(node).isEmpty() && citers.containsKey(node)) {
				leaves.add(node);
			} else {
				core.add(node);
			}
		}
		// Une feuille est toujours citée par un nœud qui a des liens : sans cœur, le graphe est vide.
		if (core.isEmpty()) {
			return List.of();
		}

		List<TreeSet<Long>> communities = labelPropagation(graph, core);
		attachLeaves(leaves, citers, communities);
		communities.sort(Comparator.<TreeSet<Long>>comparingInt(TreeSet::size).reversed()
				.thenComparing(TreeSet::first));
		return communities.stream().<Set<Long>>map(Collections::unmodifiableSet).toList();
	}

	/** {@inheritDoc} */
	@Override
	public String communitiesMethod() {
		return "Label Propagation";
	}

	private static void requireNode(Graph graph, long node) {
		if (!graph.contains(node)) {
			throw new IllegalArgumentException("L'article " + node + " n'est pas dans le graphe.");
		}
	}

	/** Pour chaque nœud cité, les nœuds qui le citent, dans l'ordre croissant. */
	private static Map<Long, List<Long>> citersByNode(Graph graph) {
		Map<Long, List<Long>> citers = new HashMap<>();
		for (long node : sorted(graph.nodes())) {
			for (long successor : graph.successors(node)) {
				citers.computeIfAbsent(successor, key -> new ArrayList<>()).add(node);
			}
		}
		return citers;
	}

	/**
	 * Label Propagation sur les seuls nœuds {@code core} et les liens directs entre eux.
	 *
	 * @return les communautés, triées par plus petit {@code pageId} : cet ordre sert à départager les feuilles
	 */
	private static List<TreeSet<Long>> labelPropagation(Graph graph, List<Long> core) {
		List<TreeSet<Long>> communities = new ArrayList<>();
		new LabelPropagationClustering<>(toUndirected(graph, core), COMMUNITIES_MAX_ITERATIONS,
				new Random(COMMUNITIES_SEED)).getClustering().getClusters()
				.forEach(cluster -> communities.add(new TreeSet<>(cluster)));
		communities.sort(Comparator.comparing(TreeSet::first));
		return communities;
	}

	/**
	 * Copie le sous-graphe des nœuds {@code nodes} en graphe JGraphT non orienté, sans boucle ni arête multiple :
	 * {@code a → b} et {@code b → a} donnent une seule arête. Les nœuds et les arêtes sont ajoutés dans l'ordre
	 * croissant des {@code pageId}, pour que le hasard de Label Propagation tombe toujours sur les mêmes nœuds.
	 */
	private static org.jgrapht.Graph<Long, DefaultEdge> toUndirected(Graph graph, List<Long> nodes) {
		org.jgrapht.Graph<Long, DefaultEdge> undirected = new SimpleGraph<>(DefaultEdge.class);
		nodes.forEach(undirected::addVertex);
		for (long node : nodes) {
			for (long successor : sorted(graph.successors(node))) {
				if (undirected.containsVertex(successor) && !undirected.containsEdge(node, successor)) {
					undirected.addEdge(node, successor);
				}
			}
		}
		return undirected;
	}

	/**
	 * Ajoute chaque feuille à la communauté majoritaire parmi les articles qui la citent ; à égalité, à la première
	 * communauté de la liste.
	 *
	 * <p>Précondition : chaque article qui cite une feuille appartient à une des {@code communities}.
	 */
	private static void attachLeaves(List<Long> leaves, Map<Long, List<Long>> citers,
			List<TreeSet<Long>> communities) {
		Map<Long, Integer> communityOf = new HashMap<>();
		for (int index = 0; index < communities.size(); index++) {
			for (long node : communities.get(index)) {
				communityOf.put(node, index);
			}
		}
		for (long leaf : leaves) {
			communities.get(majority(citers.get(leaf), communityOf)).add(leaf);
		}
	}

	/** La communauté la plus représentée parmi {@code citers} ; à égalité, celle de plus petit indice. */
	private static int majority(List<Long> citers, Map<Long, Integer> communityOf) {
		Map<Integer, Integer> votes = new TreeMap<>();
		for (long citer : citers) {
			votes.merge(communityOf.get(citer), 1, Integer::sum);
		}
		int best = -1;
		int bestVotes = 0;
		for (Map.Entry<Integer, Integer> vote : votes.entrySet()) {
			if (vote.getValue() > bestVotes) {
				best = vote.getKey();
				bestVotes = vote.getValue();
			}
		}
		return best;
	}

	/** Les nœuds dans l'ordre croissant, pour un résultat qui ne dépend pas de l'ordre d'un {@code HashSet}. */
	private static List<Long> sorted(Set<Long> nodes) {
		List<Long> result = new ArrayList<>(nodes);
		Collections.sort(result);
		return result;
	}

	/** Remonte de {@code to} jusqu'à {@code from} en suivant {@code previous}, puis remet le chemin à l'endroit. */
	private static List<Long> rebuildPath(Map<Long, Long> previous, long from, long to) {
		List<Long> path = new ArrayList<>();
		for (long node = to; node != from; node = previous.get(node)) {
			path.add(node);
		}
		path.add(from);
		Collections.reverse(path);
		return List.copyOf(path);
	}

}
