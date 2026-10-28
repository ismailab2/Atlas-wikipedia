package fr.atlas.atlas.persistence.repository;

import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.PreparedStatement;
import java.util.Collection;

class LinkBatchRepositoryImpl implements LinkBatchRepository {

	private static final String INSERT = """
			INSERT INTO link (source_page_id, target_page_id)
			SELECT ?, t.target FROM unnest(?::bigint[]) AS t(target)
			WHERE t.target <> ?
			ON CONFLICT DO NOTHING
			""";

	private final JdbcTemplate jdbc;

	LinkBatchRepositoryImpl(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public int insertIgnoringDuplicates(long sourcePageId, Collection<Long> targetPageIds) {
		if (targetPageIds.isEmpty()) {
			return 0;
		}


		Long[] targets = targetPageIds.stream().distinct().toArray(Long[]::new);
		return jdbc.update(con -> {
			PreparedStatement ps = con.prepareStatement(INSERT);
			ps.setLong(1, sourcePageId);
			ps.setArray(2, con.createArrayOf("bigint", targets));
			ps.setLong(3, sourcePageId);
			return ps;
		});
	}

}
