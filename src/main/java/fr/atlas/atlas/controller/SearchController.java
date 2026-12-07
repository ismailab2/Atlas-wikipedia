package fr.atlas.atlas.controller;

import fr.atlas.atlas.dto.SearchResponse;
import fr.atlas.atlas.exception.InvalidRequestException;
import fr.atlas.atlas.service.SearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Endpoints de recherche d'articles. Le contrôleur valide et normalise la saisie ; la recherche elle-même est
 * déléguée à {@link SearchService}.
 */
@RestController
@RequestMapping("/api/search")
@Tag(name = "Recherche")
public class SearchController {

	private final SearchService searchService;

	public SearchController(SearchService searchService) {
		this.searchService = searchService;
	}

	/**
	 * {@code GET /api/search?q=…&limit=…} : l'article dont le titre est exactement {@code q}.
	 *
	 * <p>Postcondition : une saisie vide ou faite d'espaces renvoie une liste vide, sans appeler le service.
	 *
	 * @param q     titre saisi ; les espaces autour sont retirés
	 * @param limit nombre maximal de résultats, de 1 à 50 (10 par défaut)
	 * @return les résultats, éventuellement vides
	 * @throws InvalidRequestException si la saisie fait un seul caractère (réponse 400)
	 */
	@GetMapping
	@Operation(summary = "Rechercher un article par titre exact")
	public SearchResponse search(@RequestParam String q,
			@RequestParam(defaultValue = "10") @Min(1) @Max(50) int limit) {
		String query = normalizeQuery(q);
		if (query.isEmpty()) {
			return new SearchResponse(List.of());
		}
		return searchService.search(query, limit);
	}

	/**
	 * {@code GET /api/search/suggestions?q=…&limit=…} : titres qui commencent par {@code q}, pour la liste
	 * déroulante de la barre de recherche.
	 *
	 * <p>Postcondition : une saisie vide ou faite d'espaces renvoie une liste vide, sans appeler le service.
	 *
	 * @param q     début du titre saisi ; les espaces autour sont retirés
	 * @param limit nombre maximal de suggestions, de 1 à 50 (10 par défaut)
	 * @return les suggestions, éventuellement vides
	 * @throws InvalidRequestException si la saisie fait un seul caractère (réponse 400)
	 */
	@GetMapping("/suggestions")
	@Operation(summary = "Suggestions d'articles pendant la saisie")
	public SearchResponse suggestions(@RequestParam String q,
			@RequestParam(defaultValue = "10") @Min(1) @Max(50) int limit) {
		String query = normalizeQuery(q);
		if (query.isEmpty()) {
			return new SearchResponse(List.of());
		}
		return searchService.suggest(query, limit);
	}

	/**
	 * Retire les espaces autour de la saisie.
	 *
	 * @return la saisie nettoyée : vide, ou d'au moins deux caractères
	 * @throws InvalidRequestException si la saisie nettoyée fait un seul caractère
	 */
	private String normalizeQuery(String q) {
		String query = q.strip();
		if (!query.isEmpty() && query.length() < 2) {
			throw new InvalidRequestException("La recherche doit contenir au moins deux caractères.");
		}
		return query;
	}

}
