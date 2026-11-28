package fr.atlas.atlas.service;
 
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;

import fr.atlas.atlas.client.WikiPage;
import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.dto.ArticleRef;
import fr.atlas.atlas.dto.LinkDto;
import fr.atlas.atlas.dto.LinksResponse;
import fr.atlas.atlas.dto.SummaryResponse;
import fr.atlas.atlas.exception.ArticleNotFoundException;
import fr.atlas.atlas.exception.DisambiguationPageException;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.repository.ArticleRepository;
import fr.atlas.atlas.persistence.repository.LinkRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
 
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.TransactionStatus;
 
@ExtendWith(MockitoExtension.class)
class ArticleServiceImplTest {
 
    private static final WikiPage SOURCE = new WikiPage(1, "Paris", false);
 
    @Mock
    private WikipediaClient wikipedia;
    @Mock
    private ArticleVerificationService verificationService;
    @Mock
    private ArticleSummaryService summaryService;
    @Mock
    private ArticleRepository articleRepository;
    @Mock
    private LinkRepository linkRepository;
    @Mock
    private TransactionTemplate transactions;
 
    private ArticleServiceImpl service;
 
    @BeforeEach
    void setUp() {
        service = new ArticleServiceImpl(wikipedia, verificationService, summaryService, articleRepository, linkRepository,
                transactions);
        // Permet au mock TransactionTemplate d'exécuter la lambda fournie
        lenient().doAnswer(invocation -> {
            Consumer<TransactionStatus> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactions).executeWithoutResult(any());
    }
 
    @Test
    void getLinksShouldMapSortByTitleAndFillTheResponse() {
        when(verificationService.requireExplorable(1)).thenReturn(SOURCE);
        when(wikipedia.fetchLinks(1)).thenReturn(List.of(
                new WikiPage(30, "Zèbre", false),
                new WikiPage(10, "Arc", false),
                new WikiPage(20, "Homonymie", true)));
        Article articleMock = mock(Article.class);
        when(articleRepository.findById(1L)).thenReturn(Optional.of(articleMock));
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
        when(verificationService.requireExplorable(1)).thenReturn(SOURCE);
        when(wikipedia.fetchLinks(1)).thenReturn(List.of(
                new WikiPage(1, "Paris", false),
                new WikiPage(10, "Arc", false)));
        Article articleMock = mock(Article.class);
        when(articleRepository.findById(1L)).thenReturn(Optional.of(articleMock));
        LinksResponse response = service.getLinks(1);
 
        assertEquals(List.of(new LinkDto(10, "Arc", false)), response.links());
        assertEquals(1, response.totalLinks());
    }
 
    @Test
    void getLinksShouldReturnAnEmptyListWhenTheArticleHasNoLinks() {
        when(verificationService.requireExplorable(1)).thenReturn(SOURCE);
        when(wikipedia.fetchLinks(1)).thenReturn(List.of());

        Article articleMock = mock(Article.class);
        when(articleRepository.findById(1L)).thenReturn(Optional.of(articleMock));
        LinksResponse response = service.getLinks(1);
 
        assertTrue(response.links().isEmpty());
        assertEquals(0, response.totalLinks());
    }
 
    @Test
    void getLinksShouldThrowArticleNotFoundWhenTheSourceDoesNotExist() {
        // Given : L'article n'est pas en base (findById retourne vide pour 99)
        when(articleRepository.findById(99L)).thenReturn(Optional.empty());
        // Et l'article n'existe pas non plus sur Wikipédia
        when(verificationService.requireExplorable(99)).thenThrow(new ArticleNotFoundException(99));
        // When & Then
        assertThrows(ArticleNotFoundException.class, () -> service.getLinks(99));
        // Vérification que fetchLinks n'a jamais été appelé
        verify(wikipedia, never()).fetchLinks(99);
    }
 
    @Test
    void getLinksShouldPropagateWikipediaUnavailable() {
        when(verificationService.requireExplorable(1)).thenReturn(SOURCE);
        when(wikipedia.fetchLinks(1))
                .thenThrow(new WikipediaUnavailableException(new IllegalStateException("429")));
 
        Article articleMock = mock(Article.class);
        when(articleRepository.findById(1L)).thenReturn(Optional.of(articleMock));
        assertThrows(WikipediaUnavailableException.class, () -> service.getLinks(1));
        // Rien n'est enregistré : l'article ne doit pas passer pour exploré avec une partie de ses liens.
        verify(articleRepository, never()).upsertAll(anyList());
        verify(linkRepository, never()).insertIgnoringDuplicates(anyLong(), anyList());
    }

    @Test
    void getLinksShouldReturnFromCacheWhenArticleIsAlreadyExplored() {
        // Given : un article déjà exploré en base
        Article cachedArticle = mock(Article.class);
        when(cachedArticle.getPageId()).thenReturn(1L);
        when(cachedArticle.getTitle()).thenReturn("Paris");
        when(cachedArticle.isExplored()).thenReturn(true);
        when(cachedArticle.getLinksFetchedAt()).thenReturn(Instant.now());

        when(articleRepository.findById(1L)).thenReturn(Optional.of(cachedArticle));
        when(articleRepository.findLinkTargets(1L)).thenReturn(List.of(
                // Simule des objets Link / entité retournés par findLinkTargets
                // (Adaptez selon le type retourné par findLinkTargets, ex: Article ou projection)
        ));

        // When
        LinksResponse response = service.getLinks(1);

        // Then
        assertTrue(response.fromCache());
        verify(verificationService, never()).requireExplorable(anyLong());
        verify(wikipedia, never()).fetchLinks(anyLong());
        verify(articleRepository).findLinkTargets(1L);
    }

    @Test
    void getLinksShouldFetchFromWikipediaAndSaveWhenNotCached() {
        // Given : pas de cache, l'article existe sur Wikipédia
        when(articleRepository.findById(1L)).thenReturn(Optional.empty());
        when(verificationService.requireExplorable(1)).thenReturn(SOURCE);
        when(wikipedia.fetchLinks(1)).thenReturn(List.of(
                new WikiPage(10, "Arc", false)
        ));

        // Mock pour la dernière étape de saveLinks (findById appelé à la fin)
        Article articleMock = mock(Article.class);
        when(articleRepository.findById((long) 1)).thenReturn(Optional.of(articleMock));

        // When
        LinksResponse response = service.getLinks(1);

        // Then
        assertFalse(response.fromCache());
        assertEquals(1, response.totalLinks());

        // Vérifie que la transaction a bien exécuté les opérations de saveLinks
        verify(articleRepository).upsertAll(anyList());
        verify(linkRepository).deleteAllBySourcePageId(1);
        verify(linkRepository).insertIgnoringDuplicates((long) 1, List.of((long) 10));
        verify(articleMock).markLinksFetched(any());
        verify(articleRepository).save(articleMock);
    }

@Test
    void getLinksShouldHandleLargeNumberOfLinksCorrectly() {
        // Given : une source et 500 liens générés avec un formatage alphabétique/numérique cohérent
        when(verificationService.requireExplorable(1)).thenReturn(SOURCE);

        List<WikiPage> largeWikiLinks = new java.util.ArrayList<>();
        for (int i = 500; i >= 2; i--) {
            // Utilisation d'un format %03d pour garantir le tri alphabétique correct (002, 003... 500)
            largeWikiLinks.add(new WikiPage(i, String.format("Article %03d", i), false));
        }
        // Ajout explicite d'un article 1 formaté
        largeWikiLinks.add(new WikiPage(1000, "Article 001", false));

        when(wikipedia.fetchLinks(1)).thenReturn(largeWikiLinks);

        Article articleMock = mock(Article.class);
        when(articleRepository.findById(anyLong())).thenReturn(Optional.of(articleMock));

        // When
        LinksResponse response = service.getLinks(1);

        // Then
        assertEquals(500, response.totalLinks());
        // Le tri alphabétique place "Article 001" en premier et "Article 500" en dernier
        assertEquals("Article 001", response.links().get(0).title());
        assertEquals("Article 500", response.links().get(499).title());
        
        verify(articleRepository).upsertAll(anyList());
        verify(linkRepository).insertIgnoringDuplicates(any(Long.class), anyList());
    }

    @Test
    void getLinksShouldRefuseADisambiguationPage() {
        when(articleRepository.findById(5L)).thenReturn(Optional.empty());
        when(verificationService.requireExplorable(5)).thenThrow(new DisambiguationPageException(5));

        assertThrows(DisambiguationPageException.class, () -> service.getLinks(5));
        verify(wikipedia, never()).fetchLinks(anyLong());
    }

    @Test
    void getLinksShouldFetchTheLinksOfTheRedirectTarget() {
        when(articleRepository.findById(2L)).thenReturn(Optional.empty());
        when(verificationService.requireExplorable(2)).thenReturn(SOURCE);
        when(wikipedia.fetchLinks(1)).thenReturn(List.of(new WikiPage(10, "Arc", false)));
        Article articleMock = mock(Article.class);
        when(articleRepository.findById(1L)).thenReturn(Optional.of(articleMock));

        LinksResponse response = service.getLinks(2);

        assertEquals(new ArticleRef(1, "Paris"), response.article());
        verify(linkRepository).insertIgnoringDuplicates(1L, List.of(10L));
    }

    @Test
    void getSummaryShouldDelegateToTheSummaryService() {
        SummaryResponse summary = new SummaryResponse(1, "Paris", null, "Capitale de la France.", null,
                "https://fr.wikipedia.org/wiki/Paris", false, false);
        when(summaryService.getSummary(1)).thenReturn(summary);

        assertEquals(summary, service.getSummary(1));
    }
}
