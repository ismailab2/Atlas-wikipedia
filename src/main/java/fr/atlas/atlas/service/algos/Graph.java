package fr.atlas.atlas.service.algos;

import java.util.Set;

/**
 * Graphe orienté d'articles, identifiés par leur {@code pageId}. Java pur : aucune dépendance à Spring ni à la
 * base (ADR-06).
 */
public interface Graph {

	/** Tous les nœuds, y compris ceux qui n'ont aucun lien sortant. */
	Set<Long> nodes();

	/** Les articles cités par {@code node} ; vide si le nœud n'a pas de lien sortant ou n'existe pas. */
	Set<Long> successors(long node);

	boolean contains(long node);

}
