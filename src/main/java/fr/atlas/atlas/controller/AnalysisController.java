package fr.atlas.atlas.controller;

import fr.atlas.atlas.dto.CommunitiesRequest;
import fr.atlas.atlas.dto.CommunitiesResponse;
import fr.atlas.atlas.dto.PathRequest;
import fr.atlas.atlas.dto.PathResponse;
import fr.atlas.atlas.service.AnalysisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/analysis")
@Tag(name = "Analyse du graphe")
public class AnalysisController {

	private final AnalysisService analysisService;

	public AnalysisController(AnalysisService analysisService) {
		this.analysisService = analysisService;
	}

	@PostMapping("/path")
	@Operation(summary = "Plus court chemin dans le graphe exploré")
	public PathResponse path(@RequestBody @Valid PathRequest request) {
		return analysisService.shortestPath(request);
	}

	@PostMapping("/communities")
	@Operation(summary = "Communautés du graphe exploré")
	public CommunitiesResponse communities(@RequestBody @Valid CommunitiesRequest request) {
		return analysisService.communities(request);
	}

}
