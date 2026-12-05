package fr.atlas.atlas.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Limite de requêtes par adresse IP ({@code atlas.rate-limit.*}).
 *
 * @param enabled           active la limite ; à couper seulement pour des tests de charge
 * @param requestsPerMinute requêtes {@code /api/**} autorisées par minute et par adresse
 * @param linksPerMinute    requêtes {@code /api/articles/{id}/links} autorisées par minute et par adresse : plus
 *                          strict, car un article absent du cache déclenche des dizaines d'appels à Wikipédia
 */
@ConfigurationProperties(prefix = "atlas.rate-limit")
public record RateLimitProperties(boolean enabled, int requestsPerMinute, int linksPerMinute) {
}
