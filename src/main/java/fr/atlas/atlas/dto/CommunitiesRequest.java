package fr.atlas.atlas.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Corps de {@code POST /api/analysis/communities}.
 *
 * @param explored les articles explorés par l'utilisateur ; au plus {@link AnalysisLimits#MAX_EXPLORED}
 */
public record CommunitiesRequest(
		@NotEmpty @Size(max = AnalysisLimits.MAX_EXPLORED) List<@NotNull @Positive Long> explored) {
}
