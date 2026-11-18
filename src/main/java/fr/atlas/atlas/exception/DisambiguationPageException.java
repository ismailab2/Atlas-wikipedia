package fr.atlas.atlas.exception;

/**
 * L'article est une page d'homonymie : il est affiché mais ne peut pas être exploré.
 */
public class DisambiguationPageException extends AtlasException {

	public DisambiguationPageException(long pageId) {
		super(ErrorCode.DISAMBIGUATION_PAGE,
				"Cet article est une page d'homonymie et ne peut pas être exploré (pageId " + pageId + ").");
	}

}
