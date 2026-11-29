package fr.atlas.atlas.persistence.repository;

import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.repository.ArticleBatchRepository.DiscoveredArticle;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@PersistenceTest
class ArticleBatchRepositoryTest {

	@Autowired
	private ArticleRepository articles;

	@Autowired
	private EntityManager entityManager;

	@Test
	void creeLesArticlesDecouverts() {
		articles.upsertAll(List.of(
				new DiscoveredArticle(2277, "Oxygène", false),
				new DiscoveredArticle(1092021, "Moteur (homonymie)", true)));
		entityManager.clear();

		assertThat(articles.findAll())
				.extracting(Article::getPageId, Article::getTitle, Article::isDisambiguation)
				.containsExactlyInAnyOrder(
						tuple(2277L, "Oxygène", false),
						tuple(1092021L, "Moteur (homonymie)", true));
		assertThat(articles.findById(2277L).orElseThrow().getArticleFetchedAt()).isNotNull();
	}

	@Test
	void unArticleDejaConnuGardeSonResumeEtPrendLeNouveauTitre() {
		Article moteur = new Article(43029, "Moteur", false);
		moteur.applySummary("description", "Un moteur est une machine...", null, null, null,
				Instant.now());
		articles.saveAndFlush(moteur);

		articles.upsertAll(List.of(new DiscoveredArticle(43029, "Moteur (mécanique)", false)));

		Article reloaded = articles.findById(43029L).orElseThrow();
		assertThat(reloaded.getTitle()).isEqualTo("Moteur (mécanique)");
		assertThat(reloaded.getExtract()).isEqualTo("Un moteur est une machine...");
	}

	@Test
	void unTitreRepriParUnAutreArticleEstLibere() {
		// « Mercure » était la planète ; sur Wikipédia, le titre est maintenant la page d'homonymie
		articles.saveAndFlush(new Article(4916, "Mercure", false));

		articles.upsertAll(List.of(new DiscoveredArticle(2016, "Mercure", true)));
		entityManager.clear();

		assertThat(articles.findByTitle("Mercure")).map(Article::getPageId).contains(2016L);
		assertThat(articles.findById(4916L)).map(Article::getTitle).contains("#4916");
	}

	@Test
	void unMemeArticleEnDoubleNeFaitPasEchouer() {
		articles.upsertAll(List.of(
				new DiscoveredArticle(2277, "Oxygène", false),
				new DiscoveredArticle(2277, "Oxygène", false)));

		assertThat(articles.count()).isEqualTo(1);
	}

}
