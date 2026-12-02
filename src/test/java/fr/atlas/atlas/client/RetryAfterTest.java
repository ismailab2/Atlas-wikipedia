package fr.atlas.atlas.client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RetryAfterTest {

    private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");

    @Test
    void readsANumberOfSeconds() {
        assertEquals(Optional.of(Duration.ofSeconds(120)), RetryAfter.parse("120", NOW));
        assertEquals(Optional.of(Duration.ofSeconds(5)), RetryAfter.parse(" 5 ", NOW));
    }

    @Test
    void neverReturnsANegativeDuration() {
        assertEquals(Optional.of(Duration.ZERO), RetryAfter.parse("-30", NOW));
    }

    @Test
    void readsAnHttpDate() {
        assertEquals(Optional.of(Duration.ofSeconds(90)), RetryAfter.parse("Wed, 02 Dec 2026 10:01:30 GMT", NOW));
    }

    @Test
    void aDateInThePastMeansRetryNow() {
        assertEquals(Optional.of(Duration.ZERO), RetryAfter.parse("Wed, 02 Dec 2026 09:00:00 GMT", NOW));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "bientôt", "12.5"})
    void ignoresAMissingOrUnreadableHeader(String value) {
        assertEquals(Optional.empty(), RetryAfter.parse(value, NOW));
    }
}
