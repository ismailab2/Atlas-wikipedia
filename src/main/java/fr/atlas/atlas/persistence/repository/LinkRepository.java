package fr.atlas.atlas.persistence.repository;

import fr.atlas.atlas.persistence.entity.Link;
import fr.atlas.atlas.persistence.entity.LinkId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/**
 * Lecture des liens. L'écriture en masse passe par des lots SQL (ADR-07).
 */
public interface LinkRepository extends JpaRepository<Link, LinkId>, LinkBatchRepository {

	/** Tous les liens sortants des articles donnés : de quoi reconstruire le graphe exploré. */
	@Query("select l from Link l where l.id.sourcePageId in :sourcePageIds")
	List<Link> findAllBySourcePageIdIn(@Param("sourcePageIds") Collection<Long> sourcePageIds);

	/** Supprime les liens sortants d'un article, avant de les remplacer lors d'un rafraîchissement. */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("delete from Link l where l.id.sourcePageId = :sourcePageId")
	int deleteAllBySourcePageId(@Param("sourcePageId") long sourcePageId);

}
