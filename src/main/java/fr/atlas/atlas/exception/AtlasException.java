package fr.atlas.atlas.exception;

/**
 * Erreur métier : le {@code GlobalExceptionHandler} la transforme en réponse JSON avec son code et son message.
 */
public abstract class AtlasException extends RuntimeException {

	private final ErrorCode code;

	protected AtlasException(ErrorCode code, String message) {
		super(message);
		this.code = code;
	}

	protected AtlasException(ErrorCode code, String message, Throwable cause) {
		super(message, cause);
		this.code = code;
	}

	public ErrorCode getCode() {
		return code;
	}

}
