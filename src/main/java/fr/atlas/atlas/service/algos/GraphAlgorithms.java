package fr.atlas.atlas.service.algos;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Algorithmes sur le graphe exploré. Java pur (ADR-06).
 */
public interface GraphAlgorithms {

	/**
	 * Le plus court chemin en nombre d'arcs, départ et arrivée compris.
	 *
	 * @return vide s'il n'existe aucun chemin dans ce graphe
	 */
	Optional<List<Long>> shortestPath(Graph graph, long from, long to);

	/** Partition des nœuds en communautés ; chaque nœud appartient à exactement une communauté. */
	List<Set<Long>> communities(Graph graph);

	/** Nom de l'algorithme de communautés, renvoyé au front (par exemple « Label Propagation »). */
	String communitiesMethod();

}
