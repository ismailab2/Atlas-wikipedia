package fr.atlas.atlas.dto;

/**
 * Format unique des erreurs de l'API : {@code { "code": "...", "message": "..." }}.
 */
public record ApiError(String code, String message) {
}
