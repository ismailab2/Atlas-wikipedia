package fr.atlas.atlas.service;

import fr.atlas.atlas.dto.SearchResponse;

/**
 * Recherche par titre exact et suggestions pendant la saisie.
 */
public interface SearchService {
	SearchResponse search(String query, int limit);
	SearchResponse suggest(String query, int limit);
}
