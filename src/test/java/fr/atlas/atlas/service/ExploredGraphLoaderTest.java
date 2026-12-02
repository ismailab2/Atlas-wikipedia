package fr.atlas.atlas.service;

import fr.atlas.atlas.persistence.entity.Link;
import fr.atlas.atlas.persistence.repository.LinkRepository;
import fr.atlas.atlas.service.algos.Graph;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExploredGraphLoaderTest {

	@Mock
	private LinkRepository linkRepository;

	private ExploredGraphLoader loader;

	@BeforeEach
	void setUp() {
		loader = new ExploredGraphLoader(linkRepository);
	}

	@Test
	void reconstruitLeGrapheDepuisLesLiensEnCache() {
		List<Long> explored = List.of(1L, 2L);
		when(linkRepository.findAllBySourcePageIdIn(explored))
				.thenReturn(List.of(new Link(1, 2), new Link(1, 3), new Link(2, 3)));

		Graph graph = loader.load(explored);

		assertThat(graph.nodes()).containsExactlyInAnyOrder(1L, 2L, 3L);
		assertThat(graph.successors(1)).containsExactlyInAnyOrder(2L, 3L);
		assertThat(graph.successors(2)).containsExactly(3L);
	}

	@Test
	void lesArticlesCitesNonExploresSontDesFeuilles() {
		List<Long> explored = List.of(1L);
		when(linkRepository.findAllBySourcePageIdIn(explored)).thenReturn(List.of(new Link(1, 2)));

		Graph graph = loader.load(explored);

		assertThat(graph.contains(2)).isTrue();
		assertThat(graph.successors(2)).isEmpty();
	}

	@Test
	void garderUnArticleExploreSansLienEnCache() {
		List<Long> explored = List.of(5L);
		when(linkRepository.findAllBySourcePageIdIn(explored)).thenReturn(List.of());

		Graph graph = loader.load(explored);

		assertThat(graph.nodes()).containsExactly(5L);
		assertThat(graph.successors(5)).isEmpty();
	}

}
