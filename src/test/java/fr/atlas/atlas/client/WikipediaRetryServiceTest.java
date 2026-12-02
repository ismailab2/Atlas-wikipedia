package fr.atlas.atlas.client;

import java.util.ArrayList;
import java.util.List;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import fr.atlas.atlas.config.WikipediaProperties;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import fr.atlas.atlas.exception.WikipediaTemporaryException;

class WikipediaRetryServiceTest {
    @Test
    void shouldRetryTwiceThenSucceed() {
        WikipediaProperties properties = new WikipediaProperties();
        WikipediaProperties.Retry retry = new WikipediaProperties.Retry();
        retry.setMaxRetries(3);
        retry.setInitialDelay(Duration.ofMillis(1));
        retry.setMultiplier(2.0);
        retry.setMaxDelay(Duration.ofMillis(10));
        properties.setRetry(retry);
        // On remplace l'attente réelle par une attente fictive
        WikipediaRetryService service = new WikipediaRetryService(properties, duration -> {});
        AtomicInteger attempts = new AtomicInteger(0);
        // Act : l'opération échoue deux fois puis réussit
        String result = service.execute(() -> {
            int attempt = attempts.incrementAndGet();
            if (attempt < 3) {
                throw new WikipediaTemporaryException(503);
            }
            return "SUCCESS";
        });
        assertEquals("SUCCESS", result);
        assertEquals(3, attempts.get());
    }

    @Test
    void shouldStopAfterMaxRetries() {
        WikipediaProperties properties = new WikipediaProperties();
        WikipediaProperties.Retry retry = new WikipediaProperties.Retry();
        retry.setMaxRetries(3);
        retry.setInitialDelay(Duration.ofMillis(1));
        retry.setMultiplier(2.0);
        retry.setMaxDelay(Duration.ofMillis(10));
        properties.setRetry(retry);
        WikipediaRetryService service = new WikipediaRetryService(properties, duration -> {});
        AtomicInteger attempts = new AtomicInteger(0);
        assertThrows(WikipediaTemporaryException.class,
                () -> service.execute(() -> { attempts.incrementAndGet();
                    throw new WikipediaTemporaryException(503);
                })
        );
        assertEquals(4, attempts.get());
    }

    @Test
    void shouldNotRetryPermanentException() {
        WikipediaProperties properties = new WikipediaProperties();
        WikipediaRetryService service = new WikipediaRetryService(properties, duration -> {});
        AtomicInteger attempts = new AtomicInteger(0);
        IllegalArgumentException permanentException = new IllegalArgumentException("Invalid Wikipedia request");
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> service.execute(() -> {attempts.incrementAndGet(); throw permanentException;})
        );
        assertEquals(1, attempts.get());
        assertEquals(permanentException, thrown);
    }

    @Test
    void shouldRetryOnTemporaryWikipediaException() {
        WikipediaProperties properties = new WikipediaProperties();
        WikipediaRetryService service = new WikipediaRetryService(properties, duration -> {});
        AtomicInteger attempts = new AtomicInteger(0);
        String result = service.execute(() -> {int attempt = attempts.incrementAndGet();
            if (attempt == 1) {throw new WikipediaTemporaryException(503);}
            return "SUCCESS";
        });
        assertEquals("SUCCESS", result);
        assertEquals(2, attempts.get());
    }

    @Test
    void shouldRetryOnTooManyRequests429() {
        WikipediaProperties properties = new WikipediaProperties();
        WikipediaRetryService service = new WikipediaRetryService(properties, duration -> {});
        AtomicInteger attempts = new AtomicInteger(0);
        String result = service.execute(() -> {int attempt = attempts.incrementAndGet();
            if (attempt == 1) {throw new WikipediaTemporaryException(429); }
            return "SUCCESS";
        });
        assertEquals("SUCCESS", result);
        assertEquals(2, attempts.get());
    }
    @Test
    void shouldApplyProgressiveBackoff() {
        WikipediaProperties properties = new WikipediaProperties();
        WikipediaProperties.Retry retry = new WikipediaProperties.Retry();
        retry.setMaxRetries(3);
        retry.setInitialDelay(Duration.ofSeconds(1));
        retry.setMultiplier(2.0);
        retry.setMaxDelay(Duration.ofSeconds(10));
        properties.setRetry(retry);

        List<Duration> delays = new ArrayList<>();

        WikipediaRetryService service = new WikipediaRetryService(properties, delays::add);

        assertThrows(WikipediaTemporaryException.class,
                () -> service.execute(() -> {
                    throw new WikipediaTemporaryException(503);
                })
        );

        assertEquals(
                List.of(Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(4)),
                delays
        );
    }
    @Test
    void shouldRespectMaxDelay() {
        WikipediaProperties properties = new WikipediaProperties();
        WikipediaProperties.Retry retry = new WikipediaProperties.Retry();
        retry.setMaxRetries(4);
        retry.setInitialDelay(Duration.ofSeconds(4));
        retry.setMultiplier(3.0);
        retry.setMaxDelay(Duration.ofSeconds(5));
        properties.setRetry(retry);

        List<Duration> delays = new ArrayList<>();

        WikipediaRetryService service = new WikipediaRetryService(properties, delays::add);

        assertThrows(WikipediaTemporaryException.class,
                () -> service.execute(() -> {
                    throw new WikipediaTemporaryException(503);
                })
        );

        assertEquals(
                List.of(
                        Duration.ofSeconds(4),
                        Duration.ofSeconds(5),
                        Duration.ofSeconds(5),
                        Duration.ofSeconds(5)
                ),
                delays
        );
    }

    @Test
    void shouldNotRetryOnTimeout() {
        WikipediaRetryService service = new WikipediaRetryService(new WikipediaProperties(), duration -> {});
        AtomicInteger attempts = new AtomicInteger(0);

        assertThrows(ResourceAccessException.class, () -> service.execute(() -> {
            attempts.incrementAndGet();
            throw new ResourceAccessException("Read timed out");
        }));

        assertEquals(1, attempts.get());
    }

    @Test
    void shouldWaitAtLeastTheRetryAfterRequestedByWikipedia() {
        List<Duration> delays = new ArrayList<>();
        WikipediaRetryService service = new WikipediaRetryService(new WikipediaProperties(), delays::add);
        AtomicInteger attempts = new AtomicInteger(0);

        String result = service.execute(() -> {
            if (attempts.incrementAndGet() == 1) {
                throw new WikipediaTemporaryException(429, Duration.ofSeconds(7));
            }
            return "SUCCESS";
        });

        assertEquals("SUCCESS", result);
        assertEquals(List.of(Duration.ofSeconds(7)), delays);
    }

    @Test
    void shouldKeepTheBackoffDelayWhenRetryAfterIsShorter() {
        List<Duration> delays = new ArrayList<>();
        WikipediaRetryService service = new WikipediaRetryService(new WikipediaProperties(), delays::add);
        AtomicInteger attempts = new AtomicInteger(0);

        service.execute(() -> {
            if (attempts.incrementAndGet() == 1) {
                throw new WikipediaTemporaryException(429, Duration.ZERO);
            }
            return "SUCCESS";
        });

        // initial-delay par défaut : 1 s
        assertEquals(List.of(Duration.ofSeconds(1)), delays);
    }

    @Test
    void shouldGiveUpAtOnceWhenRetryAfterExceedsMaxDelay() {
        List<Duration> delays = new ArrayList<>();
        WikipediaRetryService service = new WikipediaRetryService(new WikipediaProperties(), delays::add);
        AtomicInteger attempts = new AtomicInteger(0);

        // max-delay par défaut : 10 s
        assertThrows(WikipediaTemporaryException.class, () -> service.execute(() -> {
            attempts.incrementAndGet();
            throw new WikipediaTemporaryException(429, Duration.ofMinutes(5));
        }));

        assertEquals(1, attempts.get());
        assertEquals(List.of(), delays);
    }

}
