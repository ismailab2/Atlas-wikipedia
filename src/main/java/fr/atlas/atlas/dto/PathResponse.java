package fr.atlas.atlas.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Réponse de {@code POST /api/analysis/path} : soit un chemin, soit un message. Les champs vides sont omis.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PathResponse(boolean found, Integer length, List<ArticleRef> path, String message) {

	public static PathResponse found(List<ArticleRef> path) {
		return new PathResponse(true, path.size() - 1, List.copyOf(path), null);
	}

	public static PathResponse notFound() {
		return new PathResponse(false, null, null,
				"Aucun chemin dans le graphe exploré ; un chemin peut exister dans Wikipédia.");
	}

}
