package fr.atlas.atlas.dto;

import java.util.List;

/**
 * Une communauté : un groupe d'articles fortement liés entre eux.
 */
public record Community(int id, List<Long> pageIds) {
}
