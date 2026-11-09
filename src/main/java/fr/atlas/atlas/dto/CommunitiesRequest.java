package fr.atlas.atlas.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * Corps de {@code POST /api/analysis/communities}.
 */
public record CommunitiesRequest(@NotEmpty List<@NotNull Long> explored) {
}
