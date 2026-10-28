package fr.atlas.atlas.persistence.repository;

import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.entity.Link;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@PersistenceTest
class ArticleRepositoryTest {

	@Autowired
	private ArticleRepository articles;

	@Autowired
	private LinkRepository links;

	@Autowired
	private EntityManager entityManager;

	@Test
	void unNouveauNoeudNAQueSonTitreEtSonIndicateurDHomonymie() {
		articles.saveAndFlush(new Article(1092021, "Moteur (homonymie)", true));
		entityManager.clear();

		Article article = articles.findById(1092021L).orElseThrow();

		assertThat(article.getTitle()).isEqualTo("Moteur (homonymie)");
		assertThat(article.isDisambiguation()).isTrue();
		assertThat(article.isExplored()).isFalse();
		assertThat(article.getSummaryFetchedAt()).isNull();
		assertThat(article.getCreatedAt()).isNotNull();
	}

	@Test
	void leResumeEtLaDateDExplorationSontEnregistres() {
		Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
		Article moteur = new Article(43029, "Moteur", false);
		moteur.applySummary("machine permettant de convertir de l'énergie en mouvement mécanique",
				"Un moteur est une machine...", "https://thumb.wikimedia.org/moteur.jpg",
				"https://fr.wikipedia.org/wiki/Moteur", now.minus(30, ChronoUnit.DAYS), now);
		moteur.markLinksFetched(now);
		articles.saveAndFlush(moteur);
		entityManager.clear();

		Article reloaded = articles.findById(43029L).orElseThrow();

		assertThat(reloaded.getExtract()).isEqualTo("Un moteur est une machine...");
		assertThat(reloaded.getWikipediaUrl()).isEqualTo("https://fr.wikipedia.org/wiki/Moteur");
		assertThat(reloaded.getSummaryFetchedAt()).isEqualTo(now);
		assertThat(reloaded.isExplored()).isTrue();
	}

	@Test
	void retrouveUnArticleParSonTitre() {
		articles.saveAndFlush(new Article(43029, "Moteur", false));

		assertThat(articles.findByTitle("Moteur")).map(Article::getPageId).contains(43029L);
		assertThat(articles.findByTitle("Inexistant")).isEmpty();
	}

	@Test
	void deuxArticlesNePeuventPasAvoirLeMemeTitre() {
		articles.saveAndFlush(new Article(43029, "Moteur", false));

		assertThatThrownBy(() -> articles.saveAndFlush(new Article(99, "Moteur", false)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void donneLesArticlesCitesTriesParTitre() {
		articles.saveAllAndFlush(List.of(
				new Article(43029, "Moteur", false),
				new Article(2277, "Oxygène", false),
				new Article(49492, "Moteur Diesel", false),
				new Article(1230549, "Culasse (moteur)", false)));
		links.saveAllAndFlush(List.of(
				new Link(43029, 2277),
				new Link(43029, 49492),
				new Link(43029, 1230549),
				new Link(49492, 2277)));

		assertThat(articles.findLinkTargets(43029))
				.extracting(Article::getTitle)
				.containsExactly("Culasse (moteur)", "Moteur Diesel", "Oxygène");
	}

}
