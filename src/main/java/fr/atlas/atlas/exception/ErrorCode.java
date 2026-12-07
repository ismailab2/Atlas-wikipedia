package fr.atlas.atlas.exception;

import org.springframework.http.HttpStatus;

/**
 * Les codes d'erreur du contrat d'API, avec leur statut HTTP.
 */
public enum ErrorCode {

	INVALID_REQUEST(HttpStatus.BAD_REQUEST),
	ARTICLE_NOT_FOUND(HttpStatus.NOT_FOUND),
	DISAMBIGUATION_PAGE(HttpStatus.UNPROCESSABLE_CONTENT),
	WIKIPEDIA_UNAVAILABLE(HttpStatus.BAD_GATEWAY),
	TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS),
	INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

	private final HttpStatus status;

	ErrorCode(HttpStatus status) {
		this.status = status;
	}

	public HttpStatus status() {
		return status;
	}

}
