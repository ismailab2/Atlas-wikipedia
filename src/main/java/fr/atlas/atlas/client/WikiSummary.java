package fr.atlas.atlas.client;

import java.time.Instant;

/**
 * Le résumé d'un article ({@code page/summary}).
 *
 * @param lastModifiedAt date de dernière modification de l'article sur Wikipédia ({@code timestamp})
 */
public record WikiSummary(long pageId, String title, String description, String extract, String thumbnailUrl,
		String wikipediaUrl, boolean disambiguation, Instant lastModifiedAt) {
}
