package fr.atlas.atlas.service;

import fr.atlas.atlas.dto.SearchResponse;

/**
 * Recherche par titre exact et suggestions pendant la saisie.
 */
public interface SearchService {

	/**
	 * Cherche l'article dont le titre correspond exactement à {@code query}, en suivant les redirections.
	 *
	 * <p>Préconditions : {@code query} fait au moins 2 caractères, sans espace autour, et {@code limit} est compris
	 * entre 1 et 50 (vérifiés par le contrôleur).
	 *
	 * <p>Postcondition : au plus un résultat, l'article cible si {@code query} est une redirection ; aucun résultat
	 * si l'article n'existe pas. Un titre introuvable n'est pas une erreur.
	 *
	 * @param query titre saisi par l'utilisateur
	 * @param limit nombre maximal de résultats ; sans effet tant qu'un seul résultat est possible
	 * @return les résultats, éventuellement vides
	 * @throws fr.atlas.atlas.exception.WikipediaUnavailableException si Wikipédia ne répond pas et que le titre
	 *         n'est pas en cache
	 */
	SearchResponse search(String query, int limit);

	/**
	 * Suggestions de titres qui commencent par {@code query}, dans l'ordre de pertinence de Wikipédia. Toujours
	 * demandées à Wikipédia : leur classement change avec chaque lettre saisie, ce qui les rend inutiles à cacher.
	 *
	 * <p>Préconditions : {@code query} fait au moins 2 caractères, sans espace autour, et {@code limit} est compris
	 * entre 1 et 50 (vérifiés par le contrôleur).
	 *
	 * <p>Postconditions :
	 * <ul>
	 *   <li>au plus {@code limit} résultats, sans page inexistante ;</li>
	 *   <li>une redirection est remplacée par son article cible ;</li>
	 *   <li>les pages d'homonymie sont gardées, mais signalées par {@code disambiguation = true}.</li>
	 * </ul>
	 *
	 * @param query début du titre saisi par l'utilisateur
	 * @param limit nombre maximal de suggestions
	 * @return les suggestions, éventuellement vides
	 * @throws fr.atlas.atlas.exception.WikipediaUnavailableException si Wikipédia ne répond pas
	 */
	SearchResponse suggest(String query, int limit);

}
