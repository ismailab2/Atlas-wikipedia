package fr.atlas.atlas.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.atlas.atlas.client.WikiPage;
import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.dto.LinksResponse;
import fr.atlas.atlas.dto.LinkDto;
import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.entity.Redirect;
import fr.atlas.atlas.persistence.repository.ArticleBatchRepository.DiscoveredArticle;
import fr.atlas.atlas.persistence.repository.ArticleRepository;
import fr.atlas.atlas.persistence.repository.LinkRepository;
import fr.atlas.atlas.persistence.repository.RedirectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.mockito.Mockito.mock;
import java.time.Instant;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import fr.atlas.atlas.dto.SummaryResponse;
import fr.atlas.atlas.exception.ArticleNotFoundException;
import fr.atlas.atlas.exception.DisambiguationPageException;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.ArgumentMatchers.anyLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CachedArticleServiceTest {

	private static final long MOTEUR = 43029;
	private static final long DIESEL = 49492;

	@Mock
	private ArticleSummaryService summaryService;
	@Mock
	private ArticleVerificationService verificationService;
	@Mock
	private WikipediaClient wikipediaClient;
	@Mock
	private ArticleRepository articleRepository;
	@Mock
	private LinkRepository linkRepository;
	@Mock
	private RedirectRepository redirectRepository;

	private CachedArticleService service;
	private Article moteur;
	private Article diesel;
	private Article oxygene;

	@BeforeEach
	void setUp() {
		service = new CachedArticleService(summaryService, verificationService, wikipediaClient,
				new ObjectMapper(), articleRepository, linkRepository, redirectRepository,
				new TransactionTemplate(mock(PlatformTransactionManager.class)));
		moteur = new Article(MOTEUR, "Moteur", false);
		diesel = new Article(DIESEL, "Moteur Diesel", false);
		oxygene = new Article(2277, "Oxygène", true);
		lenient().when(verificationService.requireExplorable(MOTEUR)).thenReturn(new WikiPage(MOTEUR, "Moteur", false));
	}

	@Test
	void reutiliseLesLiensFraisSansAppelerWikipedia() {
		Instant now = Instant.now();
		moteur.markArticleFetched(now);
		moteur.markLinksFetched(now);
		when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(moteur));
		when(articleRepository.findLinkTargets(MOTEUR)).thenReturn(List.of(diesel));

		LinksResponse response = service.getLinks(MOTEUR);

		assertThat(response.fromCache()).isTrue();
		assertThat(response.links()).extracting(LinkDto::pageId).containsExactly(DIESEL);
		verify(wikipediaClient, never()).get(anyString(), any(Object[].class));
	}

	@Test
	void recupereEtSynchroniseLesArticlesLiensEtRedirectionsPuisReutiliseLeCache() {
		when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(moteur));
		when(articleRepository.findLinkTargets(MOTEUR)).thenReturn(List.of(diesel));
		when(wikipediaClient.get(anyString(), any(Object[].class))).thenReturn(ResponseEntity.ok("""
				{"query":{"pages":[{"pageid":49492,"title":"Moteur Diesel"}],
				"redirects":[{"from":"Moteur diesel","to":"Moteur Diesel"}]}}
				"""));
		when(redirectRepository.findById("Moteur diesel")).thenReturn(Optional.empty());
		when(redirectRepository.save(any(Redirect.class))).thenAnswer(invocation -> invocation.getArgument(0));

		LinksResponse firstResponse = service.getLinks(MOTEUR);
		LinksResponse secondResponse = service.getLinks(MOTEUR);

		assertThat(firstResponse.fromCache()).isFalse();
		assertThat(firstResponse.links()).extracting(LinkDto::pageId).containsExactly(DIESEL);
		assertThat(secondResponse.fromCache()).isTrue();
		verify(articleRepository).upsertAll(List.of(new DiscoveredArticle(DIESEL, "Moteur Diesel", false)));
		verify(linkRepository).deleteAllBySourcePageId(MOTEUR);
		verify(linkRepository).insertIgnoringDuplicates(MOTEUR, List.of(DIESEL));
		verify(redirectRepository).save(any(Redirect.class));
		verify(wikipediaClient).get(anyString(), any(Object[].class));
	}

	@Test
	void suitLaPaginationEtDedoublonneLesCiblesAvantInsertionParLot() {
		moteur.markLinksFetched(Instant.now().minus(Duration.ofDays(31)));
		when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(moteur));
		when(articleRepository.findLinkTargets(MOTEUR)).thenReturn(List.of(diesel, oxygene));
		when(wikipediaClient.get(anyString(), any(Object[].class))).thenReturn(
				ResponseEntity.ok("""
						{"continue":{"gplcontinue":"43029|0|Moteur Diesel","continue":"gplcontinue||"},
						 "query":{"pages":[{"pageid":49492,"title":"Moteur Diesel"}]}}
						"""),
				ResponseEntity.ok("""
						{"batchcomplete":true,"query":{"pages":[
						 {"pageid":49492,"title":"Moteur Diesel"},
						 {"pageid":2277,"title":"Oxygène","pageprops":{"disambiguation":""}}]}}
						"""));

		LinksResponse response = service.getLinks(MOTEUR);

		assertThat(response.links()).extracting(LinkDto::pageId).containsExactly(DIESEL, 2277L);
		ArgumentCaptor<java.util.Collection<Long>> targetIds = ArgumentCaptor.forClass(java.util.Collection.class);
		verify(linkRepository).insertIgnoringDuplicates(org.mockito.ArgumentMatchers.eq(MOTEUR), targetIds.capture());
		assertThat(targetIds.getValue()).containsExactly(DIESEL, 2277L);
		verify(wikipediaClient, org.mockito.Mockito.times(2)).get(anyString(), any(Object[].class));
	}

	@Test
	void renvoieLeCachePerimeQuandWikipediaEstIndisponible() {
		Instant ancienneDate = Instant.now().minus(Duration.ofDays(31));
		moteur.markLinksFetched(ancienneDate);
		when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(moteur));
		when(articleRepository.findLinkTargets(MOTEUR)).thenReturn(List.of(diesel));
		when(wikipediaClient.get(anyString(), any(Object[].class)))
				.thenThrow(new WikipediaUnavailableException(new IllegalStateException("panne")));

		LinksResponse response = service.getLinks(MOTEUR);

		assertThat(response.fromCache()).isTrue();
		assertThat(response.fetchedAt()).isEqualTo(ancienneDate);
		assertThat(response.links()).extracting(LinkDto::pageId).containsExactly(DIESEL);
		verify(linkRepository, never()).deleteAllBySourcePageId(anyLong());
	}

	@Test
	void remonteLIndisponibiliteQuandAucunCacheNExiste() {
		when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(moteur));
		when(wikipediaClient.get(anyString(), any(Object[].class)))
				.thenThrow(new WikipediaUnavailableException(new IllegalStateException("panne")));

		assertThatThrownBy(() -> service.getLinks(MOTEUR)).isInstanceOf(WikipediaUnavailableException.class);
		verify(linkRepository, never()).deleteAllBySourcePageId(anyLong());
	}

	@Test
	void ignoreLeLienDeLArticleVersLuiMeme() {
		when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(moteur));
		when(articleRepository.findLinkTargets(MOTEUR)).thenReturn(List.of(diesel));
		when(wikipediaClient.get(anyString(), any(Object[].class))).thenReturn(ResponseEntity.ok("""
				{"query":{"pages":[{"pageid":43029,"title":"Moteur"},{"pageid":49492,"title":"Moteur Diesel"}]}}
				"""));

		service.getLinks(MOTEUR);

		verify(articleRepository).upsertAll(List.of(new DiscoveredArticle(DIESEL, "Moteur Diesel", false)));
		verify(linkRepository).insertIgnoringDuplicates(MOTEUR, List.of(DIESEL));
	}

	@Test
	void leveArticleIntrouvableQuandLaSourceNEstPasEnBase() {
		when(articleRepository.findById(MOTEUR)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.getLinks(MOTEUR)).isInstanceOf(ArticleNotFoundException.class);
		verify(wikipediaClient, never()).get(anyString(), any(Object[].class));
	}

	@Test
	void refuseUnePageDHomonymieSansAppelerWikipedia() {
		doThrow(new DisambiguationPageException(MOTEUR)).when(verificationService).requireExplorable(MOTEUR);

		assertThatThrownBy(() -> service.getLinks(MOTEUR)).isInstanceOf(DisambiguationPageException.class);
		verify(wikipediaClient, never()).get(anyString(), any(Object[].class));
	}

	@Test
	void chargeLesLiensDeLaCibleQuandLaSourceEstUneRedirection() {
		long ancienIdentifiant = 1234;
		when(verificationService.requireExplorable(ancienIdentifiant)).thenReturn(new WikiPage(MOTEUR, "Moteur", false));
		moteur.markLinksFetched(Instant.now());
		when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(moteur));
		when(articleRepository.findLinkTargets(MOTEUR)).thenReturn(List.of(diesel));

		LinksResponse response = service.getLinks(ancienIdentifiant);

		assertThat(response.article().pageId()).isEqualTo(MOTEUR);
		assertThat(response.links()).extracting(LinkDto::pageId).containsExactly(DIESEL);
	}

	@Test
	void refuseUnCurseurDePaginationRepete() {
		when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(moteur));
		when(wikipediaClient.get(anyString(), any(Object[].class))).thenReturn(ResponseEntity.ok("""
				{"continue":{"gplcontinue":"43029|0|Moteur Diesel","continue":"gplcontinue||"},
				 "query":{"pages":[{"pageid":49492,"title":"Moteur Diesel"}]}}
				"""));

		assertThatThrownBy(() -> service.getLinks(MOTEUR)).isInstanceOf(WikipediaUnavailableException.class);
		verify(linkRepository, never()).deleteAllBySourcePageId(anyLong());
	}

	@Test
	void traiteUneErreurMediaWikiEnHttp200CommeUneIndisponibilite() {
		when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(moteur));
		when(wikipediaClient.get(anyString(), any(Object[].class)))
				.thenReturn(ResponseEntity.ok("{\"error\":{\"code\":\"maxlag\"}}"));

		assertThatThrownBy(() -> service.getLinks(MOTEUR)).isInstanceOf(WikipediaUnavailableException.class);
	}

	@Test
	void traiteUneReponse4xxCommeUneIndisponibilite() {
		when(articleRepository.findById(MOTEUR)).thenReturn(Optional.of(moteur));
		when(wikipediaClient.get(anyString(), any(Object[].class)))
				.thenReturn(ResponseEntity.badRequest().body("{}"));

		assertThatThrownBy(() -> service.getLinks(MOTEUR)).isInstanceOf(WikipediaUnavailableException.class);
	}

	@Test
	void unResumeMisEnCachePendantLaRecuperationDesLiensNEstPasEcrase() {
		// Le résumé est enregistré par une autre requête pendant l'appel à Wikipédia pour les liens.
		Article moteurAvecResume = new Article(MOTEUR, "Moteur", false);
		moteurAvecResume.applySummary("machine", "Un moteur...", null, null, null, Instant.now());
		when(articleRepository.findById(MOTEUR))
				.thenReturn(Optional.of(moteur), Optional.of(moteurAvecResume));
		when(articleRepository.findLinkTargets(MOTEUR)).thenReturn(List.of(diesel));
		when(wikipediaClient.get(anyString(), any(Object[].class))).thenReturn(ResponseEntity.ok("""
				{"query":{"pages":[{"pageid":49492,"title":"Moteur Diesel"}]}}
				"""));

		LinksResponse response = service.getLinks(MOTEUR);

		ArgumentCaptor<Article> saved = ArgumentCaptor.forClass(Article.class);
		verify(articleRepository).saveAndFlush(saved.capture());
		assertThat(saved.getValue().getExtract()).isEqualTo("Un moteur...");
		assertThat(saved.getValue().getLinksFetchedAt()).isNotNull();
		assertThat(response.fetchedAt()).isEqualTo(saved.getValue().getLinksFetchedAt());
	}

	@Test
	void delegueLeResumeAuServiceDeResume() {
		SummaryResponse resume = new SummaryResponse(MOTEUR, "Moteur", null, null, null, null, false, true);
		when(summaryService.getSummary(MOTEUR)).thenReturn(resume);

		assertThat(service.getSummary(MOTEUR)).isSameAs(resume);
	}
}
