package fr.atlas.atlas.dto;

import java.time.Instant;
import java.util.List;

/**
 * Réponse de {@code GET /api/articles/{pageId}/links}.
 *
 * @param fromCache vrai si les liens viennent de notre base et non de Wikipédia
 * @param fetchedAt date de récupération des liens depuis Wikipédia
 */
public record LinksResponse(ArticleRef article, List<LinkDto> links, int totalLinks, boolean fromCache,
		Instant fetchedAt) {
}
