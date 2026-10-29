package fr.atlas.atlas.dto;

/**
 * Une suggestion de recherche. {@code description} et {@code thumbnailUrl} peuvent être absents.
 */
public record SearchResult(long pageId, String title, String description, String thumbnailUrl) {
}
