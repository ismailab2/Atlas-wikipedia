package fr.atlas.atlas.client;

import java.time.Duration;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import fr.atlas.atlas.config.WikipediaProperties;
import fr.atlas.atlas.exception.WikipediaTemporaryException;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Renvoie une requête à Wikipédia après une erreur passagère (429 ou 5xx), avec une attente qui double à chaque
 * tentative ({@code initial-delay}, {@code multiplier}, {@code max-delay}).
 *
 * <p>Quand Wikipédia indique combien de temps attendre (en-tête {@code Retry-After}), ce délai est respecté : on
 * n'attend jamais moins que ce qu'il demande. S'il demande plus que {@code max-delay}, on abandonne tout de suite
 * plutôt que de faire patienter l'utilisateur : l'erreur 502 « Wikipédia ne répond pas » s'affiche sans attendre.
 */
@Component
public class WikipediaRetryService {
    private final WikipediaProperties properties;
    private final Sleeper sleeper;
    @Autowired
    public WikipediaRetryService(WikipediaProperties properties) {
        this(properties, duration -> Thread.sleep(duration.toMillis()));
    }

    public WikipediaRetryService(WikipediaProperties properties, Sleeper sleeper) {
        this.properties = properties;
        this.sleeper = sleeper;
    }

    /**
     * Exécute {@code operation}, en la relançant après chaque {@link WikipediaTemporaryException}.
     *
     * <p>Postconditions :
     * <ul>
     *   <li>au plus {@code 1 + max-retries} appels à {@code operation} ;</li>
     *   <li>avant chaque nouvelle tentative, l'attente vaut le plus grand du délai progressif et du
     *   {@code Retry-After} de Wikipédia ;</li>
     *   <li>toute autre exception remonte immédiatement, sans nouvelle tentative.</li>
     * </ul>
     *
     * @throws WikipediaTemporaryException la dernière erreur, quand les tentatives sont épuisées ou que Wikipédia
     *                                     demande d'attendre plus que {@code max-delay}
     */
    public <T> T execute(Supplier<T> operation) {
        int maxRetries = properties.getRetry().getMaxRetries();
        Duration delay = properties.getRetry().getInitialDelay();
        double multiplier = properties.getRetry().getMultiplier();
        Duration maxDelay = properties.getRetry().getMaxDelay();
        int retryCount = 0;

        while (true) {
            try {
                return operation.get();
            } catch (WikipediaTemporaryException exception) {

                if (retryCount >= maxRetries) {
                    throw exception;
                }

                Duration requested = exception.getRetryAfter().orElse(Duration.ZERO);
                if (requested.compareTo(maxDelay) > 0) {
                    throw exception;
                }

                try {
                    sleeper.sleep(requested.compareTo(delay) > 0 ? requested : delay);
                } catch (InterruptedException interruptedException) {
                    Thread.currentThread().interrupt();
                    throw exception;
                }

                retryCount++;
                long nextDelay = (long) (delay.toMillis() * multiplier);

                delay = Duration.ofMillis(Math.min(nextDelay, maxDelay.toMillis())
                );
            }
        }
    }

    @FunctionalInterface
    public interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }
}
