package fr.atlas.atlas.service.stub;

import fr.atlas.atlas.dto.ArticleRef;
import fr.atlas.atlas.dto.LinkDto;
import fr.atlas.atlas.dto.LinksResponse;
import fr.atlas.atlas.dto.SummaryResponse;
import fr.atlas.atlas.exception.ArticleNotFoundException;
import fr.atlas.atlas.exception.DisambiguationPageException;
import fr.atlas.atlas.service.ArticleService;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * Service simulé : renvoie le graphe fictif, avec les mêmes erreurs que le vrai service (article inconnu, page
 * d'homonymie). À supprimer quand la vraie implémentation arrive (Sprint 2).
 */
@Service
public class StubArticleService implements ArticleService {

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
		LinkDto article = find(pageId);
		return new SummaryResponse(pageId, article.title(), "description fictive",
				"Résumé fictif de l'article « " + article.title() + " ».", null,
				"https://fr.wikipedia.org/wiki/" + article.title().replace(' ', '_'), article.disambiguation(),
				true);
	}

	private static LinkDto find(long pageId) {
		LinkDto article = StubData.ARTICLES.get(pageId);
		if (article == null) {
			throw new ArticleNotFoundException(pageId);
		}
		return article;
	}

}
