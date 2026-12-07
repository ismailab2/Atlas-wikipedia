package fr.atlas.atlas.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.atlas.atlas.client.WikiPage;
import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.dto.SearchResponse;
import fr.atlas.atlas.exception.ArticleNotFoundException;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WikipediaSearchServiceTest {

    @Mock
    private WikipediaClient wikipediaClient;

    @Mock
    private ArticleVerificationService verificationService;

    private WikipediaSearchService searchService;

    @BeforeEach
    void setUp() {
        searchService = new WikipediaSearchService(
                wikipediaClient,
                new ObjectMapper(),
                verificationService);
    }

    @Test
    void rechercheExacteRetourneLeTitreCanoniqueSansAppelerDirectementWikipedia() {
        when(verificationService.verifyTitle("J.-J. Rousseau"))
                .thenReturn(new WikiPage(1607, "Jean-Jacques Rousseau", false));

        SearchResponse response = searchService.search("J.-J. Rousseau", 10);

        assertEquals(1, response.results().size());
        assertEquals(1607, response.results().get(0).pageId());
        assertEquals("Jean-Jacques Rousseau", response.results().get(0).title());
        assertFalse(response.results().get(0).disambiguation());
        verify(wikipediaClient, never()).get(anyString(), any(Object[].class));
    }

    @Test
    void rechercheExacteSansResultatRetourneUneListeVide() {
        when(verificationService.verifyTitle("TitreInexistant"))
                .thenThrow(new ArticleNotFoundException("TitreInexistant"));

        SearchResponse response = searchService.search("TitreInexistant", 10);

        assertTrue(response.results().isEmpty());
    }

    @Test
    void rechercheExacteLaisseRemonterUneIndisponibiliteDeWikipedia() {
        when(verificationService.verifyTitle("Mercure"))
                .thenThrow(new WikipediaUnavailableException(new RuntimeException("Connexion impossible")));

        assertThrows(WikipediaUnavailableException.class, () -> searchService.search("Mercure", 10));
    }

    @Test
    void suggestionsRestentDesRequetesEnTempsReel() {
        when(wikipediaClient.get(anyString(), any(Object[].class)))
                .thenReturn(ResponseEntity.ok("{\"query\":{\"pages\":{}}}"));

        SearchResponse response = searchService.suggest("mot", 10);

        assertTrue(response.results().isEmpty());
        verify(wikipediaClient).get(anyString(), any(Object[].class));
        verify(verificationService, never()).verifyTitle("mot");
    }
}
