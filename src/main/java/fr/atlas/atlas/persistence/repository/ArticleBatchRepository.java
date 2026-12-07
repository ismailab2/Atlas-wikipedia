package fr.atlas.atlas.persistence.repository;

import java.util.Collection;

/**
 * Écriture des articles par lots, en deux requêtes SQL quel que soit leur nombre : un article comme « Paris » cite
 * des milliers d'articles, qu'il serait trop lent d'enregistrer un par un.
 */
public interface ArticleBatchRepository {

	/**
	 * Un article tel que Wikipédia l'a décrit, avant son enregistrement.
	 *
	 * @param pageId         identifiant Wikipédia
	 * @param title          titre canonique
	 * @param disambiguation vrai pour une page d'homonymie
	 */
	record DiscoveredArticle(long pageId, String title, boolean disambiguation) {
	}

	/**
	 * Crée les articles inconnus et met à jour le titre et le statut d'homonymie des articles déjà en base.
	 *
	 * <p>Précondition : appelé dans une transaction.
	 *
	 * <p>Postconditions :
	 * <ul>
	 *   <li>chaque article de {@code discovered} est en base avec le titre et le statut donnés ; si un même
	 *   {@code pageId} apparaît plusieurs fois, la dernière occurrence l'emporte ;</li>
	 *   <li>la date de vérification de l'identité ({@code article_fetched_at}) vaut maintenant ;</li>
	 *   <li>si un autre article portait déjà un de ces titres (renommage sur Wikipédia), il prend le titre provisoire
	 *   {@code #<pageId>} pour respecter l'unicité, en attendant sa prochaine vérification ;</li>
	 *   <li>les liens, résumés et dates de récupération déjà en base ne sont pas modifiés ;</li>
	 *   <li>le contexte JPA est vidé : les entités chargées avant l'appel sont détachées et doivent être relues ou
	 *   fusionnées.</li>
	 * </ul>
	 *
	 * @param discovered articles à enregistrer ; une collection vide ne fait rien
	 */
	void upsertAll(Collection<DiscoveredArticle> discovered);

}
