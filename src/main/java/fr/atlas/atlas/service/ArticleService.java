package fr.atlas.atlas.service;

import fr.atlas.atlas.dto.LinksResponse;
import fr.atlas.atlas.dto.SummaryResponse;

/**
 * Liens et résumé d'un article : depuis le cache s'il est frais, sinon depuis Wikipédia (puis mise en cache).
 */
public interface ArticleService {

	/**
	 * Les articles cités par un article : ses liens internes vers l'espace principal de Wikipédia.
	 *
	 * <p>Précondition : {@code pageId} est strictement positif (vérifié par le contrôleur).
	 *
	 * <p>Postconditions :
	 * <ul>
	 *   <li>la réponse décrit l'article résolu : si {@code pageId} est une redirection, c'est sa cible ;</li>
	 *   <li>les liens ne contiennent ni l'article lui-même ni doublon, et sont triés par titre ;</li>
	 *   <li>l'article et ses liens sont en cache après l'appel, avec leur date de récupération.</li>
	 * </ul>
	 *
	 * @param pageId identifiant Wikipédia de l'article
	 * @return l'article, ses liens et l'origine des données (cache ou Wikipédia)
	 * @throws fr.atlas.atlas.exception.ArticleNotFoundException si l'article n'existe pas
	 * @throws fr.atlas.atlas.exception.DisambiguationPageException si c'est une page d'homonymie
	 * @throws fr.atlas.atlas.exception.WikipediaUnavailableException si Wikipédia ne répond pas et que l'article
	 *         n'est pas en cache
	 */
	LinksResponse getLinks(long pageId);

	/**
	 * Le résumé d'un article : titre, description courte, introduction, image et lien vers Wikipédia.
	 *
	 * <p>Précondition : {@code pageId} est strictement positif (vérifié par le contrôleur).
	 *
	 * <p>Postcondition : le résumé est en cache après l'appel. Une page d'homonymie a aussi un résumé, signalé par
	 * {@code disambiguation = true}.
	 *
	 * @param pageId identifiant Wikipédia de l'article
	 * @return le résumé et l'origine des données (cache ou Wikipédia)
	 * @throws fr.atlas.atlas.exception.ArticleNotFoundException si l'article n'existe pas
	 * @throws fr.atlas.atlas.exception.WikipediaUnavailableException si Wikipédia ne répond pas et que le résumé
	 *         n'est pas en cache
	 */
	SummaryResponse getSummary(long pageId);

}
