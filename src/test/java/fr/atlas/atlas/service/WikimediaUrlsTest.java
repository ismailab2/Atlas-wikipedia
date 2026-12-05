package fr.atlas.atlas.service;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class WikimediaUrlsTest {

	@ParameterizedTest
	@ValueSource(strings = {
			"https://fr.wikipedia.org/wiki/Tour_Eiffel",
			"https://upload.wikimedia.org/wikipedia/commons/thumb/a/a8/Tour_Eiffel.jpg/320px-Tour_Eiffel.jpg",
			"https://wikipedia.org/",
			"HTTPS://FR.WIKIPEDIA.ORG/wiki/Paris",
	})
	void gardeLesLiensHttpsVersWikipediaEtWikimedia(String url) {
		assertThat(WikimediaUrls.safe(url)).isEqualTo(url);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {
			"javascript:alert(1)",
			"JaVaScRiPt:alert(document.cookie)",
			"data:text/html,<script>alert(1)</script>",
			"http://fr.wikipedia.org/wiki/Paris",
			"https://evil.example/wiki/Paris",
			"https://wikipedia.org.evil.example/",
			"https://evilwikipedia.org/",
			"https://fr.wikipedia.org@evil.example/",
			"//fr.wikipedia.org/wiki/Paris",
			"/wiki/Paris",
			"https://exa mple.org/",
	})
	void refuseTousLesAutresLiens(String url) {
		assertThat(WikimediaUrls.safe(url)).isNull();
	}

}
