package fr.atlas.atlas.service.algos;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdjacencyGraphTest {

	@Test
	void unArcCreeSesDeuxNoeuds() {
		AdjacencyGraph graph = new AdjacencyGraph();

		graph.addEdge(1, 2);

		assertThat(graph.nodes()).containsExactlyInAnyOrder(1L, 2L);
		assertThat(graph.successors(1)).containsExactly(2L);
		assertThat(graph.successors(2)).isEmpty();
	}

	@Test
	void unNoeudSansLienEstQuandMemeDansLeGraphe() {
		AdjacencyGraph graph = new AdjacencyGraph();

		graph.addNode(7);

		assertThat(graph.contains(7)).isTrue();
		assertThat(graph.successors(7)).isEmpty();
	}

	@Test
	void ajouterUnNoeudExistantGardeSesArcs() {
		AdjacencyGraph graph = new AdjacencyGraph();
		graph.addEdge(1, 2);

		graph.addNode(1);

		assertThat(graph.successors(1)).containsExactly(2L);
	}

	@Test
	void ignoreLesBouclesEtLesArcsEnDouble() {
		AdjacencyGraph graph = new AdjacencyGraph();

		graph.addEdge(1, 1);
		graph.addEdge(1, 2);
		graph.addEdge(1, 2);

		assertThat(graph.successors(1)).containsExactly(2L);
	}

	@Test
	void lesArcsSontOrientes() {
		AdjacencyGraph graph = new AdjacencyGraph();

		graph.addEdge(1, 2);

		assertThat(graph.successors(2)).doesNotContain(1L);
	}

	@Test
	void unNoeudInconnuNAPasDeSuccesseur() {
		AdjacencyGraph graph = new AdjacencyGraph();

		assertThat(graph.contains(99)).isFalse();
		assertThat(graph.successors(99)).isEmpty();
	}

	@Test
	void lesEnsemblesRenvoyesNeSontPasModifiables() {
		AdjacencyGraph graph = new AdjacencyGraph();
		graph.addEdge(1, 2);

		assertThatThrownBy(() -> graph.successors(1).add(3L)).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> graph.nodes().add(3L)).isInstanceOf(UnsupportedOperationException.class);
	}

}
