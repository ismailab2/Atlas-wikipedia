package fr.atlas.atlas.controller;

import fr.atlas.atlas.dto.SearchResponse;
import fr.atlas.atlas.dto.SearchResult;
import fr.atlas.atlas.service.SearchService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SearchController.class)
class SearchControllerTest {

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private SearchService searchService;

	@Test
	void suggestionsUtilisentLeTextePartielEtLaLimiteParDefaut() throws Exception {
		given(searchService.suggest("mot", 10)).willReturn(new SearchResponse(List.of(
				new SearchResult(56755, "Mot", null, null, false),
				new SearchResult(49492, "Moteur Diesel", null, null, false))));

		mvc.perform(get("/api/search/suggestions").param("q", "  mot  "))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.results.length()").value(2))
				.andExpect(jsonPath("$.results[0].pageId").value(56755))
				.andExpect(jsonPath("$.results[1].title").value("Moteur Diesel"));
		verify(searchService).suggest("mot", 10);
	}

	@Test
	void suggestionsTransmettentLaLimiteDemandee() throws Exception {
		given(searchService.suggest("mot", 3)).willReturn(new SearchResponse(List.of()));
		mvc.perform(get("/api/search/suggestions").param("q", "mot").param("limit", "3"))
				.andExpect(status().isOk());
		verify(searchService).suggest("mot", 3);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " ", "   ", "\t\n", "\u2003"})
	void suggestionsVidesSansAppelerWikipedia(String query) throws Exception {
		mvc.perform(get("/api/search/suggestions").param("q", query))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.results").isArray())
				.andExpect(jsonPath("$.results").isEmpty());
		verifyNoInteractions(searchService);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "?q=m", "?q=mot&limit=0", "?q=mot&limit=51"})
	void suggestionsRefusentLesParametresInvalides(String parameters) throws Exception {
		mvc.perform(get("/api/search/suggestions" + parameters))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		verifyNoInteractions(searchService);
	}

	@ParameterizedTest
	@ValueSource(strings = {"mercure", "  mercure  "})
	void renvoieLesSuggestionsAvecUneLimiteDe10ParDefaut(String query) throws Exception {
		given(searchService.search("mercure", 10)).willReturn(new SearchResponse(List.of(
				new SearchResult(4916, "Mercure (planète)", "première planète du système solaire", null,false))));

		mvc.perform(get("/api/search").param("q", query))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.results[0].pageId").value(4916))
				.andExpect(jsonPath("$.results[0].title").value("Mercure (planète)"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " ", "   ", "\t\n", "\u2003"})
	void texteVideRenvoieUneListeVideSansAppelerLeService(String query) throws Exception {
		mvc.perform(get("/api/search").param("q", query))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.results").isArray())
				.andExpect(jsonPath("$.results").isEmpty());
		verifyNoInteractions(searchService);
	}

	@ParameterizedTest
	@ValueSource(strings = {"m", "  m  "})
	void texteTropCourt400(String query) throws Exception {
		mvc.perform(get("/api/search").param("q", query))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		verifyNoInteractions(searchService);
	}

	@Test
	void texteManquant400() throws Exception {
		mvc.perform(get("/api/search"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
				.andExpect(jsonPath("$.message").value("Requête invalide : paramètre q manquant"));
	}

	@Test
	void limiteTropGrande400() throws Exception {
		mvc.perform(get("/api/search").param("q", "mercure").param("limit", "500"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

}
