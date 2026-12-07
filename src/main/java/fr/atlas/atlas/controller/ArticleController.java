package fr.atlas.atlas.controller;

import fr.atlas.atlas.dto.LinksResponse;
import fr.atlas.atlas.dto.SummaryResponse;
import fr.atlas.atlas.service.ArticleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints d'un article : ses liens (pour agrandir le graphe) et son résumé (pour le panneau de détails). Les
 * erreurs levées par {@link ArticleService} sont traduites en réponses HTTP par le {@code GlobalExceptionHandler}.
 */
@RestController
@RequestMapping("/api/articles/{pageId}")
@Tag(name = "Articles")
public class ArticleController {

	private final ArticleService articleService;

	public ArticleController(ArticleService articleService) {
		this.articleService = articleService;
	}

	/**
	 * {@code GET /api/articles/{pageId}/links} : les articles cités par l'article.
	 *
	 * @param pageId identifiant Wikipédia, strictement positif (sinon 400)
	 * @return l'article et ses liens ; voir {@link ArticleService#getLinks(long)}
	 */
	@GetMapping("/links")
	@Operation(summary = "Articles cités par un article (cache, sinon Wikipédia)")
	public LinksResponse links(@PathVariable @Positive long pageId) {
		return articleService.getLinks(pageId);
	}

	/**
	 * {@code GET /api/articles/{pageId}/summary} : le résumé de l'article.
	 *
	 * @param pageId identifiant Wikipédia, strictement positif (sinon 400)
	 * @return le résumé ; voir {@link ArticleService#getSummary(long)}
	 */
	@GetMapping("/summary")
	@Operation(summary = "Détails d'un article pour le panneau (cache, sinon Wikipédia)")
	public SummaryResponse summary(@PathVariable @Positive long pageId) {
		return articleService.getSummary(pageId);
	}

}
