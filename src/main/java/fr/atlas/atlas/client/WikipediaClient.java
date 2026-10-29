package fr.atlas.atlas.client;

import java.util.List;
import java.util.Optional;

/**
 * Seul composant qui appelle l'API Wikipédia en français (ADR-02).
 * Toutes les méthodes lèvent {@link fr.atlas.atlas.exception.WikipediaUnavailableException} si Wikipédia ne
 * répond pas après les nouveaux essais. Un article inexistant n'est pas une erreur : résultat vide.
 */
public interface WikipediaClient {

	/** Suggestions pendant la saisie ({@code search/title}). Liste vide si rien ne correspond. */
	List<WikiSearchHit> search(String query, int limit);

	/** Vérifie un article à partir d'un titre ; les redirections sont suivies. Vide si l'article n'existe pas. */
	Optional<WikiPage> findByTitle(String title);

	/** Vérifie un article à partir de son identifiant. Vide si l'article n'existe pas. */
	Optional<WikiPage> findByPageId(long pageId);

	/**
	 * Tous les articles cités par un article ({@code generator=links}, en suivant les blocs {@code continue}).
	 * Les liens rouges sont ignorés ; les redirections sont résolues, sans doublon.
	 */
	List<WikiPage> fetchLinks(long pageId);

	/** Le résumé d'un article à partir de son titre. Vide si l'article n'existe pas. */
	Optional<WikiSummary> fetchSummary(String title);

}
