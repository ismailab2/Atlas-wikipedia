package fr.atlas.atlas.controller;

import fr.atlas.atlas.dto.AnalysisLimits;
import fr.atlas.atlas.dto.ArticleRef;
import fr.atlas.atlas.dto.PathRequest;
import fr.atlas.atlas.dto.PathResponse;
import fr.atlas.atlas.exception.InvalidRequestException;
import fr.atlas.atlas.service.AnalysisService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AnalysisController.class)
class AnalysisControllerTest {

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private AnalysisService analysisService;

	@Test
	void cheminTrouve() throws Exception {
		given(analysisService.shortestPath(any(PathRequest.class))).willReturn(PathResponse.found(List.of(
				new ArticleRef(43029, "Moteur"), new ArticleRef(3772710, "Piston (mécanique)"))));

		mvc.perform(post("/api/analysis/path").contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "from": 43029, "to": 3772710, "explored": [43029, 49492] }"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.found").value(true))
				.andExpect(jsonPath("$.length").value(1))
				.andExpect(jsonPath("$.path[1].title").value("Piston (mécanique)"))
				.andExpect(jsonPath("$.message").doesNotExist());
	}

	@Test
	void aucunCheminOmetLesChampsVides() throws Exception {
		given(analysisService.shortestPath(any(PathRequest.class))).willReturn(PathResponse.notFound());

		mvc.perform(post("/api/analysis/path").contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "from": 43029, "to": 2277, "explored": [43029] }"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.found").value(false))
				.andExpect(jsonPath("$.message").exists())
				.andExpect(jsonPath("$.path").doesNotExist());
	}

	@Test
	void departManquant400() throws Exception {
		mvc.perform(post("/api/analysis/path").contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "to": 2277, "explored": [43029] }"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
				.andExpect(jsonPath("$.message").value("Requête invalide : from must not be null"));
	}

	@Test
	void departHorsDuGrapheExplore400() throws Exception {
		given(analysisService.shortestPath(any(PathRequest.class))).willThrow(
				new InvalidRequestException("L'article de départ (99) n'est pas dans le graphe exploré."));

		mvc.perform(post("/api/analysis/path").contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "from": 99, "to": 2277, "explored": [43029] }"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
				.andExpect(jsonPath("$.message").value("L'article de départ (99) n'est pas dans le graphe exploré."));
	}

	@Test
	void communautesAvecListeVide400() throws Exception {
		mvc.perform(post("/api/analysis/communities").contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "explored": [] }"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void tropDArticlesExplores400SansAppelerLeService() throws Exception {
		String tooMany = LongStream.rangeClosed(1, AnalysisLimits.MAX_EXPLORED + 1)
				.mapToObj(String::valueOf).collect(Collectors.joining(","));

		mvc.perform(post("/api/analysis/communities").contentType(MediaType.APPLICATION_JSON)
						.content("{ \"explored\": [" + tooMany + "] }"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mvc.perform(post("/api/analysis/path").contentType(MediaType.APPLICATION_JSON)
						.content("{ \"from\": 1, \"to\": 2, \"explored\": [" + tooMany + "] }"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		verifyNoInteractions(analysisService);
	}

	@Test
	void identifiantNegatifOuNul400() throws Exception {
		mvc.perform(post("/api/analysis/path").contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "from": -1, "to": 2, "explored": [43029] }"""))
				.andExpect(status().isBadRequest());
		mvc.perform(post("/api/analysis/communities").contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "explored": [43029, 0] }"""))
				.andExpect(status().isBadRequest());
		verifyNoInteractions(analysisService);
	}

	@Test
	void corpsIllisible400() throws Exception {
		mvc.perform(post("/api/analysis/communities").contentType(MediaType.APPLICATION_JSON).content("{ pas du json"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
				.andExpect(jsonPath("$.message").value("Requête invalide : corps JSON manquant ou illisible"));
	}

}
