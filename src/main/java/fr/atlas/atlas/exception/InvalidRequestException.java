package fr.atlas.atlas.exception;

/**
 * Requête valide en apparence mais incohérente, par exemple un article de départ absent du graphe exploré.
 */
public class InvalidRequestException extends AtlasException {

	public InvalidRequestException(String message) {
		super(ErrorCode.INVALID_REQUEST, message);
	}

}
