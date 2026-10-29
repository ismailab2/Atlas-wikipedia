package fr.atlas.atlas.config;

import fr.atlas.atlas.dto.ApiError;
import fr.atlas.atlas.exception.AtlasException;
import fr.atlas.atlas.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.stream.Collectors;

/**
 * Transforme toutes les erreurs au format unique {@code { "code", "message" }}.
 * Les erreurs de Spring MVC (paramètre manquant ou mal typé, corps illisible, validation…) sont gérées par
 * {@link ResponseEntityExceptionHandler} : on garde leur statut et on remplace seulement le corps.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(AtlasException.class)
	ResponseEntity<ApiError> handleAtlasException(AtlasException e) {
		if (e.getCode() == ErrorCode.WIKIPEDIA_UNAVAILABLE) {
			log.warn("Wikipédia indisponible", e);
		}
		return ResponseEntity.status(e.getCode().status()).body(new ApiError(e.getCode().name(), e.getMessage()));
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ApiError> handleUnexpected(Exception e) {
		log.error("Erreur inattendue", e);
		ErrorCode code = ErrorCode.INTERNAL_ERROR;
		return ResponseEntity.status(code.status()).body(new ApiError(code.name(), "Erreur inattendue."));
	}

	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers,
			HttpStatusCode statusCode, WebRequest request) {
		ErrorCode code = statusCode.is4xxClientError() ? ErrorCode.INVALID_REQUEST : ErrorCode.INTERNAL_ERROR;
		String message = statusCode.is4xxClientError() ? "Requête invalide : " + describe(e) : "Erreur inattendue.";
		return ResponseEntity.status(statusCode).headers(headers).body(new ApiError(code.name(), message));
	}

	/** Un message lisible pour le front, sans détail technique. */
	private static String describe(Exception e) {
		return switch (e) {
			case MethodArgumentNotValidException invalid -> invalid.getFieldErrors().stream()
					.map(error -> error.getField() + " " + error.getDefaultMessage())
					.collect(Collectors.joining(", "));
			case HandlerMethodValidationException invalid -> invalid.getParameterValidationResults().stream()
					.flatMap(result -> result.getResolvableErrors().stream()
							.map(error -> result.getMethodParameter().getParameterName() + " "
									+ error.getDefaultMessage()))
					.collect(Collectors.joining(", "));
			case MissingServletRequestParameterException missing -> "paramètre " + missing.getParameterName()
					+ " manquant";
			case TypeMismatchException mismatch -> "valeur invalide " + mismatch.getValue();
			case HttpMessageNotReadableException unreadable -> "corps JSON manquant ou illisible";
			default -> e.getMessage();
		};
	}

}
