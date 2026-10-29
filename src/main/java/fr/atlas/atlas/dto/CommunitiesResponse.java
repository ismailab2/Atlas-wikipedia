package fr.atlas.atlas.dto;

import java.util.List;

/**
 * Réponse de {@code POST /api/analysis/communities}.
 *
 * @param method l'algorithme utilisé, par exemple « Label Propagation »
 */
public record CommunitiesResponse(String method, int communityCount, List<Community> communities) {
}
