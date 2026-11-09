package fr.atlas.atlas.client;

/**
 * Une suggestion renvoyée par la recherche Wikipédia. {@code thumbnailUrl} est déjà complétée par {@code https:}.
 */
public record WikiSearchHit(long pageId, String title, String description, String thumbnailUrl) {
}
