package fr.atlas.atlas.service;

import fr.atlas.atlas.dto.SearchResponse;

/**
 * Suggestions de recherche.
 */
public interface SearchService {

	SearchResponse search(String query, int limit);

}
