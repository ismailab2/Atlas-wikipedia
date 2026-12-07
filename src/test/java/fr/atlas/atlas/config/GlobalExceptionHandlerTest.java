package fr.atlas.atlas.config;

import fr.atlas.atlas.exception.WikipediaUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void wikipediaUnavailableRetourneErreurCommune() {
        WikipediaUnavailableException exception =
                new WikipediaUnavailableException(new RuntimeException("Timeout"));

        ResponseEntity<?> response = handler.handleAtlasException(exception);

        assertEquals(HttpStatus.BAD_GATEWAY, response.getStatusCode());
        assertEquals("WIKIPEDIA_UNAVAILABLE",
                ((fr.atlas.atlas.dto.ApiError) response.getBody()).code());
        assertEquals(
                "Wikipédia ne répond pas, réessayez dans quelques instants.",
                ((fr.atlas.atlas.dto.ApiError) response.getBody()).message()
        );
    }
}
