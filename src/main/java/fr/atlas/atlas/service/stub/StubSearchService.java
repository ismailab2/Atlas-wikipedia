package fr.atlas.atlas.service.stub;

import fr.atlas.atlas.dto.LinkDto;
import fr.atlas.atlas.dto.SearchResponse;
import fr.atlas.atlas.dto.SearchResult;
import fr.atlas.atlas.service.SearchService;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.Locale;

/**
 * Service simulé : cherche dans le graphe fictif. À supprimer quand la vraie implémentation arrive (Sprint 2).
 */
@Service
public class StubSearchService implements SearchService {

	@Override
	public SearchResponse search(String query, int limit) {
		String needle = query.toLowerCase(Locale.ROOT);
		return new SearchResponse(StubData.ARTICLES.values().stream()
				.filter(article -> article.title().toLowerCase(Locale.ROOT).contains(needle))
				.sorted(Comparator.comparing(LinkDto::title))
				.limit(limit)
				.map(article -> new SearchResult(article.pageId(), article.title(),
						article.disambiguation() ? "page d'homonymie de Wikimédia" : "article fictif", null))
				.toList());
	}

}
