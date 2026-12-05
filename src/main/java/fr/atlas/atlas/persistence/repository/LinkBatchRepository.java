package fr.atlas.atlas.persistence.repository;

import java.util.Collection;

/**
 * Écriture des liens par lots, en une seule requête SQL quel que soit leur nombre.
 */
public interface LinkBatchRepository {

	/**
	 * Ajoute les liens {@code sourcePageId → cible} pour chaque cible.
	 *
	 * <p>Préconditions : appelé dans une transaction ; la source et toutes les cibles existent dans la table
	 * {@code article} (clé étrangère).
	 *
	 * <p>Postconditions :
	 * <ul>
	 *   <li>chaque lien demandé existe en base ;</li>
	 *   <li>un lien déjà présent ou demandé deux fois n'est pas dupliqué ;</li>
	 *   <li>un lien de l'article vers lui-même est ignoré.</li>
	 * </ul>
	 *
	 * @param sourcePageId  article qui cite
	 * @param targetPageIds articles cités ; une collection vide ne fait rien
	 * @return le nombre de liens réellement ajoutés
	 */
	int insertIgnoringDuplicates(long sourcePageId, Collection<Long> targetPageIds);

}
