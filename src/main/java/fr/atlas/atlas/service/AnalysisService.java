package fr.atlas.atlas.service;

import fr.atlas.atlas.dto.CommunitiesRequest;
import fr.atlas.atlas.dto.CommunitiesResponse;
import fr.atlas.atlas.dto.PathRequest;
import fr.atlas.atlas.dto.PathResponse;

/**
 * Calculs sur le graphe exploré, reconstruit à partir des liens en cache des articles explorés.
 */
public interface AnalysisService {

	/**
	 * @throws fr.atlas.atlas.exception.InvalidRequestException si le départ ou l'arrivée est absent du graphe
	 */
	PathResponse shortestPath(PathRequest request);

	CommunitiesResponse communities(CommunitiesRequest request);

}
