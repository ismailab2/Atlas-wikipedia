package fr.atlas.atlas.controller;

import fr.atlas.atlas.dto.SearchResponse;
import fr.atlas.atlas.service.SearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/search")
@Tag(name = "Recherche")
public class SearchController {

	private final SearchService searchService;

	public SearchController(SearchService searchService) {
		this.searchService = searchService;
	}

	@GetMapping
	@Operation(summary = "Suggestions d'articles pendant la saisie")
	public SearchResponse search(@RequestParam @Size(min = 2) String q,
			@RequestParam(defaultValue = "10") @Min(1) @Max(50) int limit) {
		return searchService.search(q.strip(), limit);
	}

}
