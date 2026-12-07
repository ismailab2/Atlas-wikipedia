package fr.atlas.atlas.service;

import fr.atlas.atlas.dto.CommunitiesRequest;
import fr.atlas.atlas.dto.CommunitiesResponse;
import fr.atlas.atlas.dto.PathRequest;
import fr.atlas.atlas.dto.PathResponse;

/**
 * Calculs sur le graphe exploré, reconstruit à partir des liens en cache des articles explorés. Aucun appel à
 * Wikipédia : le backend est sans état et le front envoie la liste des articles qu'il a explorés (ADR-04).
 */
public interface AnalysisService {

	/**
	 * Plus court chemin orienté, en nombre de liens, entre deux articles du graphe exploré.
	 *
	 * <p>Précondition : la requête a été validée ({@code from}, {@code to} non nuls, {@code explored} non vide).
	 *
	 * <p>Postcondition : soit un chemin qui commence par {@code from}, finit par {@code to} et dont chaque pas suit
	 * un lien en cache, sans chemin plus court ; soit {@code found = false} avec un message.
	 *
	 * @param request départ, arrivée et articles explorés
	 * @return le chemin trouvé, ou l'absence de chemin
	 * @throws fr.atlas.atlas.exception.InvalidRequestException si le départ ou l'arrivée est absent du graphe
	 */
	PathResponse shortestPath(PathRequest request);

	/**
	 * Découpe le graphe exploré en communautés : des groupes d'articles fortement liés entre eux.
	 *
	 * <p>Précondition : la requête a été validée ({@code explored} non vide).
	 *
	 * <p>Postcondition : chaque article du graphe exploré est dans exactement une communauté, et la même requête
	 * donne toujours le même découpage.
	 *
	 * @param request articles explorés
	 * @return les communautés, numérotées à partir de 1, de la plus grande à la plus petite
	 */
	CommunitiesResponse communities(CommunitiesRequest request);

}
