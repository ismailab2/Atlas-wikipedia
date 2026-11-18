package fr.atlas.atlas.service.stub;

import fr.atlas.atlas.dto.ArticleRef;
import fr.atlas.atlas.dto.CommunitiesRequest;
import fr.atlas.atlas.dto.CommunitiesResponse;
import fr.atlas.atlas.dto.Community;
import fr.atlas.atlas.dto.PathRequest;
import fr.atlas.atlas.dto.PathResponse;
import fr.atlas.atlas.service.AnalysisService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Service simulé : réponses fixes tirées des exemples du contrat. À supprimer quand la vraie implémentation
 * arrive (Sprint 2).
 */
@Service
public class StubAnalysisService implements AnalysisService {

	@Override
	public PathResponse shortestPath(PathRequest request) {
		if (request.from().equals(request.to())) {
			return PathResponse.found(List.of(ref(request.from())));
		}
		if (request.from() == StubData.MOTEUR && request.to() == StubData.PISTON) {
			return PathResponse.found(List.of(ref(StubData.MOTEUR), ref(StubData.PISTON)));
		}
		return PathResponse.notFound();
	}

	@Override
	public CommunitiesResponse communities(CommunitiesRequest request) {
		List<Long> explored = request.explored().stream().distinct().toList();
		return new CommunitiesResponse("Simulation", 1, List.of(new Community(1, explored)));
	}

	private static ArticleRef ref(long pageId) {
		var article = StubData.ARTICLES.get(pageId);
		return new ArticleRef(pageId, article == null ? "Article " + pageId : article.title());
	}

}
