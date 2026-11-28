package fr.atlas.atlas.service.stub;

import fr.atlas.atlas.dto.LinkDto;
import fr.atlas.atlas.dto.SearchResponse;
import fr.atlas.atlas.dto.SearchResult;
import fr.atlas.atlas.service.SearchService;

import java.util.Comparator;
import java.util.Locale;

/**
 * Service simulé : cherche dans le graphe fictif. À supprimer quand la vraie implémentation arrive (Sprint 2).
 */
public class StubSearchService implements SearchService {

	@Override
	public SearchResponse suggest(String query, int limit) {
		return search(query, limit);
	}

	@Override
	public SearchResponse search(String query, int limit) {
		String needle = query.toLowerCase(Locale.ROOT);
		return new SearchResponse(StubData.ARTICLES.values().stream()
				.filter(article -> article.title().toLowerCase(Locale.ROOT).contains(needle))
				.sorted(Comparator.comparing(LinkDto::title))
				.limit(limit)
				.map(article -> new SearchResult(article.pageId(), article.title(),
						article.disambiguation() ? "page d'homonymie de Wikimédia" : "article fictif", null,false))
				.toList());
	}

}
