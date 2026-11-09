package fr.atlas.atlas.persistence.repository;

import fr.atlas.atlas.persistence.entity.Link;
import fr.atlas.atlas.persistence.repository.ArticleBatchRepository.DiscoveredArticle;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

@PersistenceTest
class LinkBatchRepositoryTest {

	private static final long MOTEUR = 43029;
	private static final long DIESEL = 49492;
	private static final long OXYGENE = 2277;

	@Autowired
	private ArticleRepository articles;

	@Autowired
	private LinkRepository links;

	private void creerLesArticles(long... pageIds) {
		articles.upsertAll(LongStream.of(pageIds)
				.mapToObj(id -> new DiscoveredArticle(id, "Article " + id, false))
				.toList());
	}

	@Test
	void ajouteLesLiensDUnArticle() {
		creerLesArticles(MOTEUR, DIESEL, OXYGENE);

		int added = links.insertIgnoringDuplicates(MOTEUR, List.of(DIESEL, OXYGENE));

		assertThat(added).isEqualTo(2);
		assertThat(links.findAllBySourcePageIdIn(List.of(MOTEUR)))
				.extracting(Link::getTargetPageId)
				.containsExactlyInAnyOrder(DIESEL, OXYGENE);
	}

	@Test
	void ignoreLesDoublonsEtLeLienVersSoiMeme() {
		creerLesArticles(MOTEUR, DIESEL, OXYGENE);
		links.insertIgnoringDuplicates(MOTEUR, List.of(DIESEL));

		int added = links.insertIgnoringDuplicates(MOTEUR, List.of(DIESEL, DIESEL, OXYGENE, MOTEUR));

		assertThat(added).isEqualTo(1);
		assertThat(links.findAllBySourcePageIdIn(List.of(MOTEUR))).hasSize(2);
	}

	@Test
	void uneListeVideNeFaitRien() {
		assertThat(links.insertIgnoringDuplicates(MOTEUR, List.of())).isZero();
	}

	@Test
	void insereDeuxMilleLiensEnMoinsDeDeuxSecondes() {
		List<Long> targets = LongStream.rangeClosed(1, 2_000).boxed().toList();
		creerLesArticles(MOTEUR);
		articles.upsertAll(targets.stream().map(id -> new DiscoveredArticle(id, "Article " + id, false)).toList());

		long start = System.nanoTime();
		int added = links.insertIgnoringDuplicates(MOTEUR, targets);
		long elapsedMs = (System.nanoTime() - start) / 1_000_000;

		assertThat(added).isEqualTo(2_000);
		assertThat(elapsedMs).isLessThan(2_000);
	}

}
