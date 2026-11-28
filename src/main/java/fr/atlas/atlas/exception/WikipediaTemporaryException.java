package fr.atlas.atlas.exception;

public class WikipediaTemporaryException extends RuntimeException {
    private final int statusCode;

    public WikipediaTemporaryException(int statusCode) {
        super("Temporary Wikipedia HTTP error: " + statusCode);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
