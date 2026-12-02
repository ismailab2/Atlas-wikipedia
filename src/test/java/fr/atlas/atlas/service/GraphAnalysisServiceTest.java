package fr.atlas.atlas.service;

import fr.atlas.atlas.dto.ArticleRef;
import fr.atlas.atlas.dto.CommunitiesRequest;
import fr.atlas.atlas.dto.CommunitiesResponse;
import fr.atlas.atlas.dto.Community;
import fr.atlas.atlas.dto.PathRequest;
import fr.atlas.atlas.dto.PathResponse;
import fr.atlas.atlas.exception.InvalidRequestException;
import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.repository.ArticleRepository;
import fr.atlas.atlas.service.algos.AdjacencyGraph;
import fr.atlas.atlas.service.algos.DefaultGraphAlgorithms;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Le vrai algorithme est utilisé ; seuls le chargement du graphe et la base sont simulés. */
@ExtendWith(MockitoExtension.class)
class GraphAnalysisServiceTest {

	private static final long MOTEUR = 43029;
	private static final long DIESEL = 49492;
	private static final long PISTON = 3772710;
	private static final long OXYGENE = 2277;

	@Mock
	private ExploredGraphLoader graphLoader;
	@Mock
	private ArticleRepository articleRepository;

	private GraphAnalysisService service;

	@BeforeEach
	void setUp() {
		service = new GraphAnalysisService(graphLoader, new DefaultGraphAlgorithms(), articleRepository);
	}

	/** Moteur → Moteur Diesel → Piston ; Oxygène est isolé. */
	private void givenExploredGraph(List<Long> explored) {
		AdjacencyGraph graph = new AdjacencyGraph();
		graph.addEdge(MOTEUR, DIESEL);
		graph.addEdge(DIESEL, PISTON);
		graph.addNode(OXYGENE);
		when(graphLoader.load(explored)).thenReturn(graph);
	}

	@Test
	void renvoieLeCheminAvecLesTitres() {
		List<Long> explored = List.of(MOTEUR, DIESEL);
		givenExploredGraph(explored);
		when(articleRepository.findAllById(List.of(MOTEUR, DIESEL, PISTON))).thenReturn(List.of(
				new Article(PISTON, "Piston (mécanique)", false),
				new Article(MOTEUR, "Moteur", false),
				new Article(DIESEL, "Moteur Diesel", false)));

		PathResponse response = service.shortestPath(new PathRequest(MOTEUR, PISTON, explored));

		assertThat(response.found()).isTrue();
		assertThat(response.length()).isEqualTo(2);
		assertThat(response.path()).containsExactly(
				new ArticleRef(MOTEUR, "Moteur"),
				new ArticleRef(DIESEL, "Moteur Diesel"),
				new ArticleRef(PISTON, "Piston (mécanique)"));
	}

	@Test
	void indiqueQuAucunCheminNExisteDansLeGrapheExplore() {
		List<Long> explored = List.of(MOTEUR, OXYGENE);
		givenExploredGraph(explored);

		PathResponse response = service.shortestPath(new PathRequest(MOTEUR, OXYGENE, explored));

		assertThat(response.found()).isFalse();
		assertThat(response.message()).isNotBlank();
		verify(articleRepository, never()).findAllById(anyIterable());
	}

	@Test
	void refuseUnDepartHorsDuGrapheExplore() {
		List<Long> explored = List.of(MOTEUR);
		givenExploredGraph(explored);

		assertThatThrownBy(() -> service.shortestPath(new PathRequest(99L, PISTON, explored)))
				.isInstanceOf(InvalidRequestException.class)
				.hasMessageContaining("départ");
	}

	@Test
	void refuseUneArriveeHorsDuGrapheExplore() {
		List<Long> explored = List.of(MOTEUR);
		givenExploredGraph(explored);

		assertThatThrownBy(() -> service.shortestPath(new PathRequest(MOTEUR, 99L, explored)))
				.isInstanceOf(InvalidRequestException.class)
				.hasMessageContaining("arrivée");
	}

	@Test
	void signaleUnArticleDuGrapheAbsentDuCache() {
		List<Long> explored = List.of(MOTEUR);
		givenExploredGraph(explored);
		when(articleRepository.findAllById(List.of(MOTEUR, DIESEL))).thenReturn(List.of(
				new Article(MOTEUR, "Moteur", false)));

		assertThatThrownBy(() -> service.shortestPath(new PathRequest(MOTEUR, DIESEL, explored)))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void numeroteLesCommunautesAPartirDeUnDeLaPlusGrandeALaPlusPetite() {
		// Moteur cite trois articles ; Oxygène, exploré, cite un seul article.
		List<Long> explored = List.of(MOTEUR, OXYGENE);
		AdjacencyGraph graph = new AdjacencyGraph();
		graph.addEdge(MOTEUR, DIESEL);
		graph.addEdge(MOTEUR, PISTON);
		graph.addEdge(MOTEUR, 1L);
		graph.addEdge(OXYGENE, 2L);
		when(graphLoader.load(explored)).thenReturn(graph);

		CommunitiesResponse response = service.communities(new CommunitiesRequest(explored));

		assertThat(response.method()).isEqualTo("Label Propagation");
		assertThat(response.communityCount()).isEqualTo(2);
		assertThat(response.communities()).containsExactly(
				new Community(1, List.of(1L, MOTEUR, DIESEL, PISTON)),
				new Community(2, List.of(2L, OXYGENE)));
	}

}
