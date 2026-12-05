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

/**
 * Endpoints d'analyse du graphe exploré. Ce sont des {@code POST} parce que le front envoie dans le corps la liste,
 * parfois longue, des articles qu'il a explorés. Un corps incomplet ou illisible donne une réponse 400.
 */
@RestController
@RequestMapping("/api/analysis")
@Tag(name = "Analyse du graphe")
public class AnalysisController {

	private final AnalysisService analysisService;

	public AnalysisController(AnalysisService analysisService) {
		this.analysisService = analysisService;
	}

	/**
	 * {@code POST /api/analysis/path} : plus court chemin entre deux articles.
	 *
	 * @param request départ, arrivée et articles explorés, tous obligatoires
	 * @return le chemin, ou l'absence de chemin ; voir {@link AnalysisService#shortestPath(PathRequest)}
	 */
	@PostMapping("/path")
	@Operation(summary = "Plus court chemin dans le graphe exploré")
	public PathResponse path(@RequestBody @Valid PathRequest request) {
		return analysisService.shortestPath(request);
	}

	/**
	 * {@code POST /api/analysis/communities} : communautés du graphe exploré.
	 *
	 * @param request articles explorés, au moins un
	 * @return les communautés ; voir {@link AnalysisService#communities(CommunitiesRequest)}
	 */
	@PostMapping("/communities")
	@Operation(summary = "Communautés du graphe exploré")
	public CommunitiesResponse communities(@RequestBody @Valid CommunitiesRequest request) {
		return analysisService.communities(request);
	}

}
