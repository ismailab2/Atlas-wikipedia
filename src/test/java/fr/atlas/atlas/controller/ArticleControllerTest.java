package fr.atlas.atlas.controller;

import fr.atlas.atlas.dto.ArticleRef;
import fr.atlas.atlas.dto.LinkDto;
import fr.atlas.atlas.dto.LinksResponse;
import fr.atlas.atlas.exception.ArticleNotFoundException;
import fr.atlas.atlas.exception.DisambiguationPageException;
import fr.atlas.atlas.exception.WikipediaUnavailableException;
import fr.atlas.atlas.service.ArticleService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ArticleController.class)
class ArticleControllerTest {

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private ArticleService articleService;

	@Test
	void renvoieLesLiensAuFormatDuContrat() throws Exception {
		given(articleService.getLinks(43029)).willReturn(new LinksResponse(new ArticleRef(43029, "Moteur"),
				List.of(new LinkDto(49492, "Moteur Diesel", false)), 1, true,
				Instant.parse("2026-10-16T14:20:00Z")));

		mvc.perform(get("/api/articles/43029/links"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.article.pageId").value(43029))
				.andExpect(jsonPath("$.links[0].title").value("Moteur Diesel"))
				.andExpect(jsonPath("$.links[0].disambiguation").value(false))
				.andExpect(jsonPath("$.totalLinks").value(1))
				.andExpect(jsonPath("$.fromCache").value(true))
				.andExpect(jsonPath("$.fetchedAt").value("2026-10-16T14:20:00Z"));
	}

	@Test
	void articleInexistant404() throws Exception {
		given(articleService.getLinks(999)).willThrow(new ArticleNotFoundException(999));

		mvc.perform(get("/api/articles/999/links"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("ARTICLE_NOT_FOUND"));
	}

	@Test
	void pageDHomonymie422() throws Exception {
		given(articleService.getLinks(1092021)).willThrow(new DisambiguationPageException(1092021));

		mvc.perform(get("/api/articles/1092021/links"))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("DISAMBIGUATION_PAGE"));
	}

	@Test
	void wikipediaIndisponible502() throws Exception {
		given(articleService.getSummary(43029)).willThrow(new WikipediaUnavailableException(new IOException()));

		mvc.perform(get("/api/articles/43029/summary"))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value("WIKIPEDIA_UNAVAILABLE"));
	}

	@Test
	void wikipediaIndisponiblePourLesLiens502() throws Exception {
		given(articleService.getLinks(43029)).willThrow(new WikipediaUnavailableException(new IOException()));

		mvc.perform(get("/api/articles/43029/links"))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value("WIKIPEDIA_UNAVAILABLE"));
	}

	@Test
	void resumeDArticleInexistant404() throws Exception {
		given(articleService.getSummary(999)).willThrow(new ArticleNotFoundException(999));

		mvc.perform(get("/api/articles/999/summary"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("ARTICLE_NOT_FOUND"));
	}

	@Test
	void erreurInattendue500SansDetailTechnique() throws Exception {
		given(articleService.getSummary(43029)).willThrow(new IllegalStateException("détail interne"));

		mvc.perform(get("/api/articles/43029/summary"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
				.andExpect(jsonPath("$.message").value("Erreur inattendue."));
	}

	@Test
	void identifiantQuiNestPasUnNombre400() throws Exception {
		mvc.perform(get("/api/articles/abc/links"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void identifiantNegatif400() throws Exception {
		mvc.perform(get("/api/articles/-5/links"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

}
