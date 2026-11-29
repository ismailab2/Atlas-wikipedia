package fr.atlas.atlas.persistence.repository;

import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.entity.Redirect;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

@PersistenceTest
class RedirectRepositoryTest {

	@Autowired
	private ArticleRepository articles;

	@Autowired
	private RedirectRepository redirects;

	@Test
	void unTitreRedirigeMeneAuVraiArticle() {
		articles.saveAndFlush(new Article(1377936, "États-Unis", false));
		redirects.saveAndFlush(new Redirect("USA", 1377936, Instant.now()));

		assertThat(redirects.findById("USA")).map(Redirect::getToPageId).contains(1377936L);
	}

    @Test
    void uneRedirectionExistantePeutEtreRafraichieSansDoublon() {
        articles.saveAllAndFlush(java.util.List.of(
                new Article(1377936, "États-Unis", false),
                new Article(999, "Amérique", false)));
        redirects.saveAndFlush(new Redirect("USA", 1377936, Instant.now().minus(40, ChronoUnit.DAYS)));
        Redirect redirect = redirects.findById("USA").orElseThrow();
        Instant refreshedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);

        redirect.redirectTo(999, refreshedAt);
        redirects.saveAndFlush(redirect);

        assertThat(redirects.count()).isEqualTo(1);
        assertThat(redirects.findById("USA")).get()
                .satisfies(saved -> {
                    assertThat(saved.getToPageId()).isEqualTo(999L);
                    assertThat(saved.getFetchedAt()).isEqualTo(refreshedAt);
                });
    }

}
