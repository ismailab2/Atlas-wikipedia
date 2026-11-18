package fr.atlas.atlas.controller;

import fr.atlas.atlas.dto.SearchResponse;
import fr.atlas.atlas.dto.SearchResult;
import fr.atlas.atlas.service.SearchService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.BDDMockito.given;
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
	void renvoieLesSuggestionsAvecUneLimiteDe10ParDefaut() throws Exception {
		given(searchService.search("mercure", 10)).willReturn(new SearchResponse(List.of(
				new SearchResult(4916, "Mercure (planète)", "première planète du système solaire", null,false))));

		mvc.perform(get("/api/search").param("q", "mercure"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.results[0].pageId").value(4916))
				.andExpect(jsonPath("$.results[0].title").value("Mercure (planète)"));
	}

	@Test
	void texteTropCourt400() throws Exception {
		mvc.perform(get("/api/search").param("q", "m"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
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
