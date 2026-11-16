
package fr.atlas.atlas.dto;

/**
 * Une suggestion de recherche Wikipédia.
 * description et thumbnailUrl peuvent être absents.
 * disambiguation indique si la page est une page d'homonymie.
 */
public record SearchResult(long pageId, String title, String description, String thumbnailUrl, boolean disambiguation) {}
