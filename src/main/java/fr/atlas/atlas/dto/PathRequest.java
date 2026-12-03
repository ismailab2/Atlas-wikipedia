package fr.atlas.atlas.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Corps de {@code POST /api/analysis/path}.
 *
 * @param from     article de départ, identifiant Wikipédia strictement positif
 * @param to       article d'arrivée, identifiant Wikipédia strictement positif
 * @param explored les articles explorés par l'utilisateur : le graphe est reconstruit à partir de leurs liens ; au
 *                 plus {@link AnalysisLimits#MAX_EXPLORED}
 */
public record PathRequest(
		@NotNull @Positive Long from,
		@NotNull @Positive Long to,
		@NotEmpty @Size(max = AnalysisLimits.MAX_EXPLORED) List<@NotNull @Positive Long> explored) {
}
