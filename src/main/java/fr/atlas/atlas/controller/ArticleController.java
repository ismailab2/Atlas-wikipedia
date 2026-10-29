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

@RestController
@RequestMapping("/api/articles/{pageId}")
@Tag(name = "Articles")
public class ArticleController {

	private final ArticleService articleService;

	public ArticleController(ArticleService articleService) {
		this.articleService = articleService;
	}

	@GetMapping("/links")
	@Operation(summary = "Articles cités par un article (cache, sinon Wikipédia)")
	public LinksResponse links(@PathVariable @Positive long pageId) {
		return articleService.getLinks(pageId);
	}

	@GetMapping("/summary")
	@Operation(summary = "Détails d'un article pour le panneau (cache, sinon Wikipédia)")
	public SummaryResponse summary(@PathVariable @Positive long pageId) {
		return articleService.getSummary(pageId);
	}

}
