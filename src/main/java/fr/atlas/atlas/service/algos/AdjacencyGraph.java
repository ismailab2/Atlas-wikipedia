package fr.atlas.atlas.service.algos;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Graphe orienté d'articles stocké en listes d'adjacence : pour chaque nœud, l'ensemble des articles qu'il cite.
 * Java pur : aucune dépendance à Spring ni à la base (ADR-06).
 *
 * <p>Invariants :
 * <ul>
 *   <li>tout nœud cité par un arc est aussi un nœud du graphe ;</li>
 *   <li>il n'y a ni boucle ({@code a → a}) ni arc en double.</li>
 * </ul>
 *
 * <p>Cette classe n'est pas thread-safe : le graphe est construit puis lu dans une même requête.
 */
public final class AdjacencyGraph implements Graph {

	private final Map<Long, Set<Long>> successors = new HashMap<>();

	/**
	 * Ajoute un nœud sans lien sortant.
	 *
	 * <p>Postcondition : {@code contains(node)} est vrai. Sans effet si le nœud existait déjà : ses arcs sont gardés.
	 *
	 * @param node identifiant de l'article ({@code pageId})
	 */
	public void addNode(long node) {
		successors.computeIfAbsent(node, key -> new HashSet<>());
	}

	/**
	 * Ajoute l'arc {@code from → to} : l'article {@code from} cite l'article {@code to}.
	 *
	 * <p>Postconditions :
	 * <ul>
	 *   <li>{@code contains(from)} et {@code contains(to)} sont vrais, les nœuds étant créés si besoin ;</li>
	 *   <li>{@code successors(from)} contient {@code to}, sauf si {@code from == to} : une boucle est ignorée ;</li>
	 *   <li>ajouter deux fois le même arc n'a pas plus d'effet que l'ajouter une fois.</li>
	 * </ul>
	 *
	 * @param from article source
	 * @param to   article cité
	 */
	public void addEdge(long from, long to) {
		addNode(from);
		addNode(to);
		if (from != to) {
			successors.get(from).add(to);
		}
	}

	/**
	 * {@inheritDoc}
	 *
	 * @return une vue non modifiable, qui suit les ajouts faits ensuite au graphe
	 */
	@Override
	public Set<Long> nodes() {
		return Collections.unmodifiableSet(successors.keySet());
	}

	/**
	 * {@inheritDoc}
	 *
	 * @return une vue non modifiable ; un ensemble vide si le nœud n'existe pas
	 */
	@Override
	public Set<Long> successors(long node) {
		return Collections.unmodifiableSet(successors.getOrDefault(node, Set.of()));
	}

	/**
	 * Indique si l'article est un nœud du graphe, qu'il ait des liens ou non.
	 *
	 * @param node identifiant de l'article
	 * @return vrai si le nœud a été ajouté par {@link #addNode} ou par {@link #addEdge}
	 */
	@Override
	public boolean contains(long node) {
		return successors.containsKey(node);
	}

}
