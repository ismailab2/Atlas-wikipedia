package fr.atlas.atlas.service.stub;

import fr.atlas.atlas.dto.ArticleRef;
import fr.atlas.atlas.dto.LinkDto;
import fr.atlas.atlas.dto.LinksResponse;
import fr.atlas.atlas.dto.SummaryResponse;
import fr.atlas.atlas.exception.ArticleNotFoundException;
import fr.atlas.atlas.exception.DisambiguationPageException;
import fr.atlas.atlas.service.ArticleService;
import fr.atlas.atlas.service.ArticleSummaryService;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * Service en partie simulé : les liens viennent encore du graphe fictif (en attendant US-16 et US-17), le résumé
 * vient déjà de Wikipédia (US-18). À supprimer quand le vrai service des liens arrive.
 */
@Profile("test")
public class StubArticleService implements ArticleService {

	private final ArticleSummaryService summaryService;

	public StubArticleService(ArticleSummaryService summaryService) {
		this.summaryService = summaryService;
	}

	@Override
	public LinksResponse getLinks(long pageId) {
		LinkDto article = find(pageId);
		if (article.disambiguation()) {
			throw new DisambiguationPageException(pageId);
		}
		List<LinkDto> links = StubData.LINKS.getOrDefault(pageId, List.of()).stream()
				.map(StubData.ARTICLES::get)
				.toList();
		return new LinksResponse(new ArticleRef(pageId, article.title()), links, links.size(), true, Instant.now());
	}

	@Override
	public SummaryResponse getSummary(long pageId) {
		return summaryService.getSummary(pageId);
	}

	private static LinkDto find(long pageId) {
		LinkDto article = StubData.ARTICLES.get(pageId);
		if (article == null) {
			throw new ArticleNotFoundException(pageId);
		}
		return article;
	}

}
