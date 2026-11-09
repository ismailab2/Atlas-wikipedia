package fr.atlas.atlas.dto;

/**
 * Réponse de {@code GET /api/articles/{pageId}/summary} : le contenu du panneau de détails.
 */
public record SummaryResponse(long pageId, String title, String description, String extract, String thumbnailUrl,
		String wikipediaUrl, boolean disambiguation, boolean fromCache) {
}
