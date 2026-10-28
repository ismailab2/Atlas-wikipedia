package fr.atlas.atlas.persistence.repository;

import fr.atlas.atlas.persistence.entity.Article;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ArticleRepository extends JpaRepository<Article, Long> {

	Optional<Article> findByTitle(String title);

	/** Les articles cités par un article, triés par titre. */
	@Query("""
			select a from Article a
			join Link l on l.id.targetPageId = a.pageId
			where l.id.sourcePageId = :sourcePageId
			order by a.title
			""")
	List<Article> findLinkTargets(@Param("sourcePageId") long sourcePageId);

}
