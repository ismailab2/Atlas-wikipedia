package fr.atlas.atlas.persistence.repository;

import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.entity.Redirect;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;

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

}
