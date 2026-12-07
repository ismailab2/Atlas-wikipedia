package fr.atlas.atlas.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityHeadersFilterTest {

	private final SecurityHeadersFilter filter = new SecurityHeadersFilter();

	private MockHttpServletResponse responseFor(String uri) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();
		filter.doFilter(request, response, chain);
		assertThat(chain.getRequest()).as("la requête continue son chemin").isSameAs(request);
		return response;
	}

	@Test
	void ajouteLesEnTetesDeSecuriteALaPage() throws Exception {
		MockHttpServletResponse response = responseFor("/");

		assertThat(response.getHeader("Content-Security-Policy"))
				.contains("default-src 'self'", "script-src 'self'", "style-src 'self' 'sha256-",
						"img-src 'self' data: https://*.wikimedia.org", "frame-ancestors 'none'",
						"object-src 'none'")
				.doesNotContain("unsafe-inline", "unsafe-eval");
		assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
		assertThat(response.getHeader("X-Frame-Options")).isEqualTo("DENY");
		assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
	}

	@Test
	void protegeAussiLesReponsesDeLApi() throws Exception {
		MockHttpServletResponse response = responseFor("/api/articles/43029/links");

		assertThat(response.getHeader("Content-Security-Policy")).isEqualTo(SecurityHeadersFilter.CONTENT_SECURITY_POLICY);
		assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
	}

	@Test
	void autoriseLesStylesEnLigneSeulementPourSwagger() throws Exception {
		MockHttpServletResponse response = responseFor("/swagger-ui/index.html");

		assertThat(response.getHeader("Content-Security-Policy"))
				.contains("style-src 'self' 'unsafe-inline'", "script-src 'self'", "frame-ancestors 'none'");
	}

}
