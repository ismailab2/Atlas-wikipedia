package fr.atlas.atlas.persistence.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.sql.PreparedStatement;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

class ArticleBatchRepositoryImpl implements ArticleBatchRepository {

	private static final String FREE_TITLES = """
			UPDATE article a
			SET title = '#' || a.page_id
			FROM unnest(?::bigint[], ?::text[]) AS d(page_id, title)
			WHERE a.title = d.title AND a.page_id <> d.page_id
			""";

	private static final String UPSERT = """
			INSERT INTO article (page_id, title, is_disambiguation)
			SELECT * FROM unnest(?::bigint[], ?::text[], ?::boolean[])
			ON CONFLICT (page_id) DO UPDATE
			SET title = EXCLUDED.title,
			    is_disambiguation = EXCLUDED.is_disambiguation,
			    article_fetched_at = CURRENT_TIMESTAMP
			""";

	private final JdbcTemplate jdbc;
	@PersistenceContext
	private EntityManager entityManager;

	ArticleBatchRepositoryImpl(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public void upsertAll(Collection<DiscoveredArticle> discovered) {
		Map<Long, DiscoveredArticle> byPageId = new LinkedHashMap<>();
		discovered.forEach(article -> byPageId.put(article.pageId(), article));
		if (byPageId.isEmpty()) {
			return;
		}
		List<DiscoveredArticle> articles = List.copyOf(byPageId.values());
		Long[] pageIds = articles.stream().map(DiscoveredArticle::pageId).toArray(Long[]::new);
		String[] titles = articles.stream().map(DiscoveredArticle::title).toArray(String[]::new);
		Boolean[] disambiguations = articles.stream().map(DiscoveredArticle::disambiguation).toArray(Boolean[]::new);
		entityManager.flush();

		jdbc.update(con -> {
			PreparedStatement ps = con.prepareStatement(FREE_TITLES);
			ps.setArray(1, con.createArrayOf("bigint", pageIds));
			ps.setArray(2, con.createArrayOf("text", titles));
			return ps;
		});
		jdbc.update(con -> {
			PreparedStatement ps = con.prepareStatement(UPSERT);
			ps.setArray(1, con.createArrayOf("bigint", pageIds));
			ps.setArray(2, con.createArrayOf("text", titles));
			ps.setArray(3, con.createArrayOf("boolean", disambiguations));
			return ps;
		});
		entityManager.clear();
	}

}
