package fr.atlas.atlas.service.algos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;

/**
 * Algorithmes sur le graphe exploré. Java pur : aucune dépendance à Spring ni à la base (ADR-06).
 *
 * <p>Les résultats sont déterministes : à longueur égale, le même graphe donne toujours le même chemin, car les
 * successeurs d'un nœud sont parcourus dans l'ordre croissant de leur {@code pageId}.
 */
public final class DefaultGraphAlgorithms implements GraphAlgorithms {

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
	 * Pas encore implémenté : arrive avec l'US-33 (Label Propagation).
	 *
	 * @throws UnsupportedOperationException toujours
	 */
	@Override
	public List<Set<Long>> communities(Graph graph) {
		throw new UnsupportedOperationException("Communautés : US-33");
	}

	/**
	 * Pas encore implémenté : arrive avec l'US-33.
	 *
	 * @throws UnsupportedOperationException toujours
	 */
	@Override
	public String communitiesMethod() {
		throw new UnsupportedOperationException("Communautés : US-33");
	}

	private static void requireNode(Graph graph, long node) {
		if (!graph.contains(node)) {
			throw new IllegalArgumentException("L'article " + node + " n'est pas dans le graphe.");
		}
	}

	/** Les successeurs dans l'ordre croissant, pour un résultat qui ne dépend pas de l'ordre d'un {@code HashSet}. */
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
