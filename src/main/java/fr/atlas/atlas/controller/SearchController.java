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

@RestController
@RequestMapping("/api/search")
@Tag(name = "Recherche")
public class SearchController {

	private final SearchService searchService;

	public SearchController(SearchService searchService) {
		this.searchService = searchService;
	}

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

	private String normalizeQuery(String q) {
		String query = q.strip();
		if (!query.isEmpty() && query.length() < 2) {
			throw new InvalidRequestException("La recherche doit contenir au moins deux caractères.");
		}
		return query;
	}

}
