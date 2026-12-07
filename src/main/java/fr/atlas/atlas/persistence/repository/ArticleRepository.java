package fr.atlas.atlas.persistence.repository;

import fr.atlas.atlas.persistence.entity.Article;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Accès aux articles en cache. Les méthodes CRUD viennent de Spring Data ; l'écriture par lots vient de
 * {@link ArticleBatchRepository}.
 */
public interface ArticleRepository extends JpaRepository<Article, Long>, ArticleBatchRepository {

	/**
	 * L'article qui porte exactement ce titre. Le titre est unique en base : il y a au plus un résultat.
	 *
	 * @param title titre canonique Wikipédia, sensible à la casse
	 * @return l'article ; vide s'il n'est pas en cache
	 */
	Optional<Article> findByTitle(String title);

	/**
	 * Les articles cités par un article, d'après les liens en cache.
	 *
	 * <p>Postcondition : chaque article cité apparaît une fois, et la liste est triée par titre.
	 *
	 * @param sourcePageId identifiant de l'article qui cite
	 * @return les articles cités ; vide si l'article n'a pas de lien en cache
	 */
	@Query("""
			select a from Article a
			join Link l on l.id.targetPageId = a.pageId
			where l.id.sourcePageId = :sourcePageId
			order by a.title
			""")
	List<Article> findLinkTargets(@Param("sourcePageId") long sourcePageId);

}
