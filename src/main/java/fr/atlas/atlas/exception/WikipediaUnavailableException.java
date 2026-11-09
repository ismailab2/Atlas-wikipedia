package fr.atlas.atlas.exception;

/**
 * Wikipédia ne répond pas (délai dépassé, erreur 5xx, 429 après les nouveaux essais) et l'information n'est pas
 * en cache.
 */
public class WikipediaUnavailableException extends AtlasException {

	public WikipediaUnavailableException(Throwable cause) {
		super(ErrorCode.WIKIPEDIA_UNAVAILABLE, "Wikipédia ne répond pas, réessayez dans quelques instants.", cause);
	}

}
