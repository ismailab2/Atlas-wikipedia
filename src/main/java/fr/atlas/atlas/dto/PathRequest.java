package fr.atlas.atlas.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * Corps de {@code POST /api/analysis/path}.
 *
 * @param explored les articles explorés par l'utilisateur : le graphe est reconstruit à partir de leurs liens
 */
public record PathRequest(@NotNull Long from, @NotNull Long to, @NotEmpty List<@NotNull Long> explored) {
}
