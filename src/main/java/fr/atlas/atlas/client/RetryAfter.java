package fr.atlas.atlas.client;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/**
 * Lecture de l'en-tête HTTP {@code Retry-After} (RFC 9110, § 10.2.3), par lequel Wikipédia indique combien de temps
 * attendre après une réponse 429 ou 503.
 */
final class RetryAfter {

    private RetryAfter() {
    }

    /**
     * Convertit la valeur de l'en-tête en durée d'attente.
     *
     * <p>Deux formes sont acceptées : un nombre de secondes ({@code "120"}) ou une date HTTP
     * ({@code "Wed, 02 Dec 2026 10:00:00 GMT"}).
     *
     * <p>Postconditions : la durée renvoyée n'est jamais négative ; une date déjà passée donne une durée nulle.
     *
     * @param value valeur de l'en-tête, ou {@code null} s'il est absent
     * @param now   instant de réception de la réponse, pour convertir une date en durée
     * @return la durée à attendre ; vide si l'en-tête est absent ou illisible
     */
    static Optional<Duration> parse(String value, Instant now) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String trimmed = value.trim();
        try {
            return Optional.of(Duration.ofSeconds(Math.max(0, Long.parseLong(trimmed))));
        } catch (NumberFormatException notSeconds) {
            return parseHttpDate(trimmed, now);
        }
    }

    private static Optional<Duration> parseHttpDate(String value, Instant now) {
        try {
            Instant retryAt = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            Duration wait = Duration.between(now, retryAt);
            return Optional.of(wait.isNegative() ? Duration.ZERO : wait);
        } catch (DateTimeParseException unreadable) {
            return Optional.empty();
        }
    }
}
