package fr.atlas.atlas.service;
 
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
 
import fr.atlas.atlas.client.WikiPage;
import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.dto.ArticleRef;
import fr.atlas.atlas.dto.LinkDto;
import fr.atlas.atlas.dto.LinksResponse;
import fr.atlas.atlas.exception.ArticleNotFoundException;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
 
import java.util.List;
import java.util.Optional;
 
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
 
@ExtendWith(MockitoExtension.class)
class ArticleServiceImplTest {
 
    private static final WikiPage SOURCE = new WikiPage(1, "Paris", false);
 
    @Mock
    private WikipediaClient wikipedia;
 
    private ArticleServiceImpl service;
 
    @BeforeEach
    void setUp() {
        service = new ArticleServiceImpl(wikipedia);
    }
 
    @Test
    void getLinksShouldMapSortByTitleAndFillTheResponse() {
        when(wikipedia.findByPageId(1)).thenReturn(Optional.of(SOURCE));
        when(wikipedia.fetchLinks(1)).thenReturn(List.of(
                new WikiPage(30, "Zèbre", false),
                new WikiPage(10, "Arc", false),
                new WikiPage(20, "Homonymie", true)));
 
        LinksResponse response = service.getLinks(1);
 
        assertEquals(new ArticleRef(1, "Paris"), response.article());
        assertEquals(
                List.of(new LinkDto(10, "Arc", false),
                        new LinkDto(20, "Homonymie", true),
                        new LinkDto(30, "Zèbre", false)),
                response.links());
        assertEquals(3, response.totalLinks());
        assertFalse(response.fromCache());
        assertNotNull(response.fetchedAt());
    }
 
    @Test
    void getLinksShouldDropTheSelfLink() {
        when(wikipedia.findByPageId(1)).thenReturn(Optional.of(SOURCE));
        when(wikipedia.fetchLinks(1)).thenReturn(List.of(
                new WikiPage(1, "Paris", false),
                new WikiPage(10, "Arc", false)));
 
        LinksResponse response = service.getLinks(1);
 
        assertEquals(List.of(new LinkDto(10, "Arc", false)), response.links());
        assertEquals(1, response.totalLinks());
    }
 
    @Test
    void getLinksShouldReturnAnEmptyListWhenTheArticleHasNoLinks() {
        when(wikipedia.findByPageId(1)).thenReturn(Optional.of(SOURCE));
        when(wikipedia.fetchLinks(1)).thenReturn(List.of());
 
        LinksResponse response = service.getLinks(1);
 
        assertTrue(response.links().isEmpty());
        assertEquals(0, response.totalLinks());
    }
 
    @Test
    void getLinksShouldThrowArticleNotFoundWhenTheSourceDoesNotExist() {
        when(wikipedia.findByPageId(99)).thenReturn(Optional.empty());
 
        assertThrows(ArticleNotFoundException.class, () -> service.getLinks(99));
        verify(wikipedia, never()).fetchLinks(99);
    }
 
    @Test
    void getLinksShouldPropagateWikipediaUnavailable() {
        when(wikipedia.findByPageId(1)).thenReturn(Optional.of(SOURCE));
        when(wikipedia.fetchLinks(1))
                .thenThrow(new WikipediaUnavailableException(new IllegalStateException("429")));
 
        assertThrows(WikipediaUnavailableException.class, () -> service.getLinks(1));
    }
}