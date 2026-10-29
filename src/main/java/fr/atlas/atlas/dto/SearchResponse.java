package fr.atlas.atlas.dto;

import java.util.List;

/**
 * Réponse de {@code GET /api/search} : liste vide si rien ne correspond.
 */
public record SearchResponse(List<SearchResult> results) {
}
