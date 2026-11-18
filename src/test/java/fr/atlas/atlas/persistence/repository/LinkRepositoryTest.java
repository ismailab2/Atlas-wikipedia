package fr.atlas.atlas.persistence.repository;

import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.entity.Link;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@PersistenceTest
class LinkRepositoryTest {

	private static final long MOTEUR = 43029;
	private static final long DIESEL = 49492;
	private static final long OXYGENE = 2277;

	@Autowired
	private ArticleRepository articles;

	@Autowired
	private LinkRepository links;

	@BeforeEach
	void creerLeGraphe() {
		articles.saveAllAndFlush(List.of(
				new Article(MOTEUR, "Moteur", false),
				new Article(DIESEL, "Moteur Diesel", false),
				new Article(OXYGENE, "Oxygène", false)));
		links.saveAllAndFlush(List.of(
				new Link(MOTEUR, DIESEL),
				new Link(MOTEUR, OXYGENE),
				new Link(DIESEL, OXYGENE)));
	}

	@Test
	void donneLesLiensSortantsDesArticlesExplores() {
		assertThat(links.findAllBySourcePageIdIn(List.of(MOTEUR)))
				.extracting(Link::getTargetPageId)
				.containsExactlyInAnyOrder(DIESEL, OXYGENE);

		assertThat(links.findAllBySourcePageIdIn(List.of(MOTEUR, DIESEL))).hasSize(3);
	}

	@Test
	void supprimeSeulementLesLiensDeLArticleRafraichi() {
		int deleted = links.deleteAllBySourcePageId(MOTEUR);

		assertThat(deleted).isEqualTo(2);
		assertThat(links.findAll()).containsExactly(new Link(DIESEL, OXYGENE));
	}

	@Test
	void unLienVersUnArticleAbsentEstRefuse() {
		assertThatThrownBy(() -> links.saveAndFlush(new Link(MOTEUR, 999_999)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void supprimerUnArticleSupprimeSesLiens() {
		articles.deleteById(DIESEL);
		articles.flush();

		assertThat(links.findAll()).containsExactly(new Link(MOTEUR, OXYGENE));
	}

}
