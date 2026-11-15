package fr.atlas.atlas.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.dto.SearchResponse;
import fr.atlas.atlas.exception.WikipediaUnavailableException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WikipediaSearchServiceTest {

    @Mock
    private WikipediaClient wikipediaClient;

    private WikipediaSearchService searchService;

    @BeforeEach
    void setUp() {
        searchService = new WikipediaSearchService(
                wikipediaClient,
                new ObjectMapper()
        );
    }

    
    @Test
    void rechercheReussieRetourneLeTitreCanoniqueEtLePageId() {
        String json = """
                {
                "query": {
                    "pages": {
                    "123": {
                        "pageid": 123,
                        "title": "Java"
                    }
                    }
                }
                }
                """;

        when(wikipediaClient.get(anyString(), any(Object[].class)))
                .thenReturn(ResponseEntity.ok(json));

        SearchResponse response = searchService.search("Java", 10);

        assertEquals(1, response.results().size());
        assertEquals(123, response.results().get(0).pageId());
        assertEquals("Java", response.results().get(0).title());
    }


    @Test
    void rechercheSansResultatRetourneUneListeVide() {
        String json = """
                {
                  "query": {
                    "pages": {}
                  }
                }
                """;

        when(wikipediaClient.get(anyString(), any(Object[].class)))
                .thenReturn(ResponseEntity.ok(json));

        SearchResponse response = searchService.search("TitreInexistant", 10);

        assertNotNull(response);
        assertTrue(response.results().isEmpty());
    }

    @Test
    void rechercheAvecEspacesEtCaracteresSpeciauxTransmetLeTitre() {
        String query = "Jean-Jacques Rousseau & Économie";

        String json = """
                {
                  "query": {
                    "pages": {
                      "456": {
                        "pageid": 456,
                        "title": "Jean-Jacques Rousseau"
                      }
                    }
                  }
                }
                """;

        when(wikipediaClient.get(anyString(), any(Object[].class)))
                .thenReturn(ResponseEntity.ok(json));

        SearchResponse response = searchService.search(query, 10);

        assertEquals(1, response.results().size());
        assertEquals(456, response.results().get(0).pageId());
        assertEquals(
                "Jean-Jacques Rousseau",
                response.results().get(0).title()
        );

        verify(wikipediaClient).get(contains("titles={query}"), eq(query));   
    }

    @Test
    void rechercheIdentifieUnePageHomonymie() {
        String json = """
                {
                  "query": {
                    "pages": {
                      "123": {
                        "pageid": 123,
                        "title": "Mercure",
                        "pageprops": {
                          "disambiguation": ""
                        }
                      }
                    }
                  }
                }
                """;

        when(wikipediaClient.get(anyString(), any(Object[].class)))
                .thenReturn(ResponseEntity.ok(json));

        SearchResponse response = searchService.search("Mercure", 10);

        assertEquals(1, response.results().size());
        assertTrue(response.results().get(0).disambiguation());
    }

    @Test
    void rechercheIdentifieUnePageNormale() {
        String json = """
                {
                  "query": {
                    "pages": {
                      "456": {
                        "pageid": 456,
                        "title": "Mercure (planète)"
                      }
                    }
                  }
                }
                """;

        when(wikipediaClient.get(anyString(), any(Object[].class)))
                .thenReturn(ResponseEntity.ok(json));

        SearchResponse response = searchService.search("Mercure", 10);

        assertEquals(1, response.results().size());
        assertFalse(response.results().get(0).disambiguation());
    }

    @Test
    void erreurDeCommunicationRemonteException() {
        when(wikipediaClient.get(anyString(), any(Object[].class)))
                .thenThrow(new WikipediaUnavailableException(
                        new RuntimeException("Connexion impossible")
                ));

        assertThrows(
                WikipediaUnavailableException.class,
                () -> searchService.search("Mercure", 10)
        );
    }

    @Test
    void rechercheAvecRedirectionRetourneLeTitreCanonique() {
        String json = """
                {
                "query": {
                    "redirects": [
                    {
                        "from": "J.-J. Rousseau",
                        "to": "Jean-Jacques Rousseau"
                    }
                    ],
                    "pages": {
                    "1607": {
                        "pageid": 1607,
                        "title": "Jean-Jacques Rousseau"
                    }
                    }
                }
                }
                """;

        when(wikipediaClient.get(anyString(), any(Object[].class)))
                .thenReturn(ResponseEntity.ok(json));

        SearchResponse response =
                searchService.search("J.-J. Rousseau", 10);

        assertEquals(1, response.results().size());
        assertEquals(1607, response.results().get(0).pageId());
        assertEquals(
                "Jean-Jacques Rousseau",
                response.results().get(0).title()
        );
    }

}
