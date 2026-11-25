package fr.atlas.atlas.client;

import java.time.Duration;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import fr.atlas.atlas.config.WikipediaProperties;
import fr.atlas.atlas.exception.WikipediaTemporaryException;
import org.springframework.beans.factory.annotation.Autowired;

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

    public <T> T execute(Supplier<T> operation) {
        int maxRetries = properties.getRetry().getMaxRetries();
        Duration delay = properties.getRetry().getInitialDelay();
        double multiplier = properties.getRetry().getMultiplier();
        Duration maxDelay = properties.getRetry().getMaxDelay();
        int retryCount = 0;

        while (true) {
            try {
                return operation.get();
            } catch (ResourceAccessException | WikipediaTemporaryException exception) {

                if (retryCount >= maxRetries) {
                    throw exception;
                }

                try {
                    sleeper.sleep(delay);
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
