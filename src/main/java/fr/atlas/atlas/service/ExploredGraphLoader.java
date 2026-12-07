package fr.atlas.atlas.service;

import fr.atlas.atlas.persistence.entity.Link;
import fr.atlas.atlas.persistence.repository.LinkRepository;
import fr.atlas.atlas.service.algos.AdjacencyGraph;
import fr.atlas.atlas.service.algos.Graph;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;

/**
 * Reconstruit le graphe exploré par l'utilisateur à partir des liens en cache dans PostgreSQL.
 *
 * <p>Le backend est sans état (ADR-04) : le front envoie la liste des articles qu'il a explorés, et le graphe est
 * recalculé à chaque requête d'analyse. Aucun appel à Wikipédia n'est fait ici : un article exploré a forcément
 * ses liens en cache, puisque {@code GET /api/articles/{id}/links} les y a enregistrés.
 */
@Component
public class ExploredGraphLoader {

	private final LinkRepository linkRepository;

	public ExploredGraphLoader(LinkRepository linkRepository) {
		this.linkRepository = linkRepository;
	}

	/**
	 * Construit le graphe des articles explorés et des articles qu'ils citent.
	 *
	 * <p>Précondition : {@code explored} n'est ni nul ni vide (vérifié par la validation des requêtes).
	 *
	 * <p>Postconditions :
	 * <ul>
	 *   <li>chaque article exploré est un nœud du graphe, même s'il n'a aucun lien en cache ;</li>
	 *   <li>chaque lien en cache dont la source est explorée est un arc du graphe ;</li>
	 *   <li>les articles cités mais non explorés sont des feuilles : ils n'ont aucun successeur.</li>
	 * </ul>
	 *
	 * @param explored identifiants des articles explorés ; les doublons sont sans effet
	 * @return un nouveau graphe, indépendant des appels précédents
	 */
	@Transactional(readOnly = true)
	public Graph load(Collection<Long> explored) {
		AdjacencyGraph graph = new AdjacencyGraph();
		explored.forEach(graph::addNode);
		for (Link link : linkRepository.findAllBySourcePageIdIn(explored)) {
			graph.addEdge(link.getSourcePageId(), link.getTargetPageId());
		}
		return graph;
	}

}
