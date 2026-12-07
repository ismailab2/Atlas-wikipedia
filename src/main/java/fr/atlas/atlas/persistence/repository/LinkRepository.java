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

	/**
	 * Tous les liens sortants des articles donnés : de quoi reconstruire le graphe exploré.
	 *
	 * @param sourcePageIds articles dont on veut les liens ; ceux qui n'ont aucun lien en cache sont ignorés
	 * @return les liens, sans ordre particulier
	 */
	@Query("select l from Link l where l.id.sourcePageId in :sourcePageIds")
	List<Link> findAllBySourcePageIdIn(@Param("sourcePageIds") Collection<Long> sourcePageIds);

	/**
	 * Supprime les liens sortants d'un article, avant de les remplacer lors d'un rafraîchissement.
	 *
	 * <p>Précondition : appelé dans une transaction.
	 *
	 * <p>Postcondition : l'article n'a plus aucun lien sortant en base. Le contexte JPA est synchronisé avant la
	 * suppression et vidé après.
	 *
	 * @param sourcePageId article dont on supprime les liens
	 * @return le nombre de liens supprimés
	 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("delete from Link l where l.id.sourcePageId = :sourcePageId")
	int deleteAllBySourcePageId(@Param("sourcePageId") long sourcePageId);

}
