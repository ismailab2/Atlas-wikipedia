package fr.atlas.atlas.service.algos;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DefaultGraphAlgorithmsTest {

	private final DefaultGraphAlgorithms algorithms = new DefaultGraphAlgorithms();

	/** Construit un graphe à partir d'arcs écrits {@code {source, cible}}. */
	private static AdjacencyGraph graph(long[]... edges) {
		AdjacencyGraph graph = new AdjacencyGraph();
		for (long[] edge : edges) {
			graph.addEdge(edge[0], edge[1]);
		}
		return graph;
	}

	@Test
	void trouveUnCheminDirect() {
		AdjacencyGraph graph = graph(new long[] {1, 2});

		assertThat(algorithms.shortestPath(graph, 1, 2)).contains(List.of(1L, 2L));
	}

	@Test
	void prefereLeCheminLePlusCourtAuPremierTrouve() {
		// 1 → 2 → 3 → 4 et le raccourci 1 → 5 → 4
		AdjacencyGraph graph = graph(new long[] {1, 2}, new long[] {2, 3}, new long[] {3, 4},
				new long[] {1, 5}, new long[] {5, 4});

		assertThat(algorithms.shortestPath(graph, 1, 4)).contains(List.of(1L, 5L, 4L));
	}

	@Test
	void departEgalArriveeDonneUnCheminDeLongueurZero() {
		AdjacencyGraph graph = graph(new long[] {1, 2});

		assertThat(algorithms.shortestPath(graph, 1, 1)).contains(List.of(1L));
	}

	@Test
	void respecteLeSensDesLiens() {
		AdjacencyGraph graph = graph(new long[] {1, 2});

		assertThat(algorithms.shortestPath(graph, 2, 1)).isEmpty();
	}

	@Test
	void renvoieVideQuandLArriveeEstInatteignable() {
		AdjacencyGraph graph = graph(new long[] {1, 2}, new long[] {3, 4});

		assertThat(algorithms.shortestPath(graph, 1, 4)).isEmpty();
	}

	@Test
	void neBouclePasSurUnCycle() {
		AdjacencyGraph graph = graph(new long[] {1, 2}, new long[] {2, 3}, new long[] {3, 1});
		graph.addNode(9);

		assertThat(algorithms.shortestPath(graph, 1, 9)).isEmpty();
		assertThat(algorithms.shortestPath(graph, 3, 2)).contains(List.of(3L, 1L, 2L));
	}

	@Test
	void choisitToujoursLeMemeCheminALongueurEgale() {
		// Deux chemins de longueur 2 : par 3 et par 2. Le plus petit pageId passe en premier.
		AdjacencyGraph graph = graph(new long[] {1, 3}, new long[] {3, 4}, new long[] {1, 2}, new long[] {2, 4});

		assertThat(algorithms.shortestPath(graph, 1, 4)).contains(List.of(1L, 2L, 4L));
	}

	@Test
	void refuseUnDepartOuUneArriveeHorsDuGraphe() {
		AdjacencyGraph graph = graph(new long[] {1, 2});

		assertThatThrownBy(() -> algorithms.shortestPath(graph, 99, 2)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> algorithms.shortestPath(graph, 1, 99)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void lesCommunautesArriventAvecLUs33() {
		AdjacencyGraph graph = graph(new long[] {1, 2});

		assertThatThrownBy(() -> algorithms.communities(graph)).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(algorithms::communitiesMethod).isInstanceOf(UnsupportedOperationException.class);
	}

}
