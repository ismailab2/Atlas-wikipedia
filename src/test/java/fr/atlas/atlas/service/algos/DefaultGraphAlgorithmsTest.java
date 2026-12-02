package fr.atlas.atlas.service.algos;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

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

	// ---------- Communautés ----------

	/** Ajoute au graphe un article exploré {@code center} qui cite les articles {@code leaves}. */
	private static void addStar(AdjacencyGraph graph, long center, long... leaves) {
		for (long leaf : leaves) {
			graph.addEdge(center, leaf);
		}
	}

	@Test
	void deuxArticlesSansLienCommunFormentDeuxCommunautes() {
		AdjacencyGraph graph = new AdjacencyGraph();
		addStar(graph, 1, 101, 102, 103, 104, 105, 106);
		addStar(graph, 2, 201, 202, 203, 204);

		List<Set<Long>> communities = algorithms.communities(graph);

		assertThat(communities).containsExactly(
				Set.of(1L, 101L, 102L, 103L, 104L, 105L, 106L),
				Set.of(2L, 201L, 202L, 203L, 204L));
	}

	@Test
	void chaqueNoeudEstDansExactementUneCommunaute() {
		AdjacencyGraph graph = new AdjacencyGraph();
		addStar(graph, 1, 101, 102, 103, 300);
		addStar(graph, 2, 201, 202, 203, 300);
		// Liens dans les deux sens : une seule arête une fois le graphe rendu non orienté.
		graph.addEdge(1, 2);
		graph.addEdge(2, 1);

		List<Set<Long>> communities = algorithms.communities(graph);

		List<Long> allNodes = communities.stream().flatMap(Set::stream).toList();
		assertThat(allNodes).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(graph.nodes());
		assertThat(communities).allSatisfy(community -> assertThat(community).isNotEmpty());
	}

	@Test
	void desArticlesExploresReliesDirectementFormentUneCommunaute() {
		// Chaque article cite beaucoup de feuilles, mais aussi les deux autres : ils doivent rester ensemble.
		AdjacencyGraph graph = new AdjacencyGraph();
		addStar(graph, 1, 101, 102, 103, 104, 105, 2, 3);
		addStar(graph, 2, 201, 202, 203, 204, 205, 3);
		addStar(graph, 3, 301, 302, 303, 304, 305);

		assertThat(algorithms.communities(graph)).hasSize(1);
	}

	@Test
	void uneFeuilleCiteeParPlusieursArticlesRejointLaCommunauteMajoritaire() {
		// 1 et 2 sont reliés ; 3 est à part. La feuille 300 est citée par 1, 2 et 3.
		AdjacencyGraph graph = new AdjacencyGraph();
		addStar(graph, 1, 2, 101, 300);
		addStar(graph, 2, 201, 300);
		addStar(graph, 3, 301, 300);

		assertThat(algorithms.communities(graph)).containsExactly(
				Set.of(1L, 2L, 101L, 201L, 300L),
				Set.of(3L, 301L));
	}

	@Test
	void aEgaliteUneFeuilleRejointLaCommunauteDuPlusPetitPageId() {
		AdjacencyGraph graph = new AdjacencyGraph();
		addStar(graph, 2, 201, 300);
		addStar(graph, 1, 101, 300);

		assertThat(algorithms.communities(graph)).containsExactly(
				Set.of(1L, 101L, 300L),
				Set.of(2L, 201L));
	}

	@Test
	void unArticleSansLienFormeSaPropreCommunaute() {
		AdjacencyGraph graph = new AdjacencyGraph();
		addStar(graph, 1, 101, 102);
		graph.addNode(7);

		assertThat(algorithms.communities(graph)).containsExactly(Set.of(1L, 101L, 102L), Set.of(7L));
	}

	@Test
	void lesCommunautesSontTrieesDeLaPlusGrandeALaPlusPetite() {
		AdjacencyGraph graph = new AdjacencyGraph();
		addStar(graph, 5, 501);
		addStar(graph, 1, 101);
		addStar(graph, 3, 301, 302, 303);

		List<Set<Long>> communities = algorithms.communities(graph);

		assertThat(communities).extracting(Set::size).containsExactly(4, 2, 2);
		assertThat(communities.get(1)).contains(1L);
		assertThat(communities.get(2)).contains(5L);
	}

	@Test
	void leMemeGrapheDonneToujoursLesMemesCommunautes() {
		AdjacencyGraph graph = new AdjacencyGraph();
		addStar(graph, 1, 101, 102, 103, 300, 301);
		addStar(graph, 2, 201, 202, 203, 300, 301);
		addStar(graph, 3, 301, 302, 303);

		assertThat(algorithms.communities(graph)).isEqualTo(algorithms.communities(graph));
	}

	@Test
	void unGrapheVideNAAucuneCommunaute() {
		assertThat(algorithms.communities(new AdjacencyGraph())).isEmpty();
	}

	@Test
	void indiqueLAlgorithmeDeCommunautes() {
		assertThat(algorithms.communitiesMethod()).isEqualTo("Label Propagation");
	}

}
