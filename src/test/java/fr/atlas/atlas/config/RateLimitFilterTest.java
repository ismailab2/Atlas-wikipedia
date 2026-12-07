package fr.atlas.atlas.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

	private static final String LINKS = "/api/articles/43029/links";
	private static final String SUMMARY = "/api/articles/43029/summary";

	/** Horloge qu'on avance à la main ; démarre 10 s après le début d'une minute. */
	private static final class MovableClock extends Clock {
		private Instant now = Instant.parse("2026-12-03T10:00:10Z");

		void advance(Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public Instant instant() {
			return now;
		}

		@Override
		public java.time.ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}
	}

	private final MovableClock clock = new MovableClock();

	private RateLimitFilter filter(boolean enabled, int requests, int links) {
		return new RateLimitFilter(new RateLimitProperties(enabled, requests, links), new ObjectMapper(), clock);
	}

	private static MockHttpServletResponse call(RateLimitFilter filter, String uri, String address) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
		request.setRemoteAddr(address);
		MockHttpServletResponse response = new MockHttpServletResponse();
		filter.doFilter(request, response, new MockFilterChain());
		return response;
	}

	@Test
	void refuseAuDelaDeLaLimiteAvecUne429Lisible() throws Exception {
		RateLimitFilter filter = filter(true, 3, 100);
		for (int i = 0; i < 3; i++) {
			assertThat(call(filter, SUMMARY, "10.0.0.1").getStatus()).isEqualTo(200);
		}

		MockHttpServletResponse refused = call(filter, SUMMARY, "10.0.0.1");

		assertThat(refused.getStatus()).isEqualTo(429);
		assertThat(refused.getHeader("Retry-After")).isEqualTo("50");
		assertThat(refused.getContentType()).startsWith("application/json");
		assertThat(refused.getContentAsString()).contains("\"code\":\"TOO_MANY_REQUESTS\"");
	}

	@Test
	void chaqueAdresseASaPropreLimite() throws Exception {
		RateLimitFilter filter = filter(true, 1, 100);
		call(filter, SUMMARY, "10.0.0.1");

		assertThat(call(filter, SUMMARY, "10.0.0.1").getStatus()).isEqualTo(429);
		assertThat(call(filter, SUMMARY, "10.0.0.2").getStatus()).isEqualTo(200);
	}

	@Test
	void unEnTeteXForwardedForNePermetPasDeContournerLaLimite() throws Exception {
		RateLimitFilter filter = filter(true, 1, 100);
		call(filter, SUMMARY, "10.0.0.1");
		MockHttpServletRequest request = new MockHttpServletRequest("GET", SUMMARY);
		request.setRemoteAddr("10.0.0.1");
		request.addHeader("X-Forwarded-For", "203.0.113.7");
		MockHttpServletResponse response = new MockHttpServletResponse();

		filter.doFilter(request, response, new MockFilterChain());

		assertThat(response.getStatus()).isEqualTo(429);
	}

	@Test
	void leCompteurRepartAZeroALaMinuteSuivanteEtOublieLesAnciennesAdresses() throws Exception {
		RateLimitFilter filter = filter(true, 1, 100);
		call(filter, SUMMARY, "10.0.0.1");
		call(filter, SUMMARY, "10.0.0.2");
		assertThat(call(filter, SUMMARY, "10.0.0.1").getStatus()).isEqualTo(429);

		clock.advance(Duration.ofSeconds(50));

		assertThat(call(filter, SUMMARY, "10.0.0.1").getStatus()).isEqualTo(200);
		assertThat(filter.trackedAddresses()).isEqualTo(1);
	}

	@Test
	void lesLiensOntUneLimitePlusStricte() throws Exception {
		RateLimitFilter filter = filter(true, 100, 2);
		call(filter, LINKS, "10.0.0.1");
		call(filter, LINKS, "10.0.0.1");

		assertThat(call(filter, LINKS, "10.0.0.1").getStatus()).isEqualTo(429);
		assertThat(call(filter, SUMMARY, "10.0.0.1").getStatus()).isEqualTo(200);
	}

	@Test
	void neLimitePasLesFichiersDeLaPage() throws Exception {
		RateLimitFilter filter = filter(true, 1, 1);
		call(filter, "/app.js", "10.0.0.1");

		assertThat(call(filter, "/app.js", "10.0.0.1").getStatus()).isEqualTo(200);
	}

	@Test
	void peutEtreDesactive() throws Exception {
		RateLimitFilter filter = filter(false, 1, 1);
		call(filter, SUMMARY, "10.0.0.1");

		assertThat(call(filter, SUMMARY, "10.0.0.1").getStatus()).isEqualTo(200);
	}

}
