package fr.atlas.atlas.exception;

import java.time.Duration;
import java.util.Optional;

/**
 * Erreur passagère de Wikipédia (429 ou 5xx) : la requête peut réussir si on la renvoie plus tard. Elle ne sort
 * jamais du client : après les nouvelles tentatives, elle devient une {@link WikipediaUnavailableException}.
 */
public class WikipediaTemporaryException extends RuntimeException {

    private final int statusCode;
    private final transient Duration retryAfter;

    /**
     * @param statusCode code HTTP renvoyé par Wikipédia
     */
    public WikipediaTemporaryException(int statusCode) {
        this(statusCode, null);
    }

    /**
     * @param statusCode code HTTP renvoyé par Wikipédia
     * @param retryAfter délai d'attente demandé par Wikipédia (en-tête {@code Retry-After}) ; {@code null} s'il n'en
     *                   a pas donné
     */
    public WikipediaTemporaryException(int statusCode, Duration retryAfter) {
        super("Temporary Wikipedia HTTP error: " + statusCode);
        this.statusCode = statusCode;
        this.retryAfter = retryAfter;
    }

    public int getStatusCode() {
        return statusCode;
    }

    /** Le délai demandé par Wikipédia avant de réessayer, s'il en a donné un. */
    public Optional<Duration> getRetryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
