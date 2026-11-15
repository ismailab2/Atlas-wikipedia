package fr.atlas.atlas.service;

import fr.atlas.atlas.dto.LinksResponse;
import fr.atlas.atlas.dto.SummaryResponse;

/**
 * Liens et résumé d'un article : depuis le cache s'il est frais, sinon depuis Wikipédia (puis mise en cache).
 */
public interface ArticleService {

	/**,
	 * @throws fr.atlas.atlas.exception.ArticleNotFoundException si l'article n'existe pas
	 * @throws fr.atlas.atlas.exception.DisambiguationPageException si c'est une page d'homonymie
	 * @throws fr.atlas.atlas.exception.WikipediaUnavailableException si Wikipédia ne répond pas et que l'article
	 *         n'est pas en cache
	 */
	LinksResponse getLinks(long pageId);

	/**
	 * @throws fr.atlas.atlas.exception.ArticleNotFoundException si l'article n'existe pas
	 * @throws fr.atlas.atlas.exception.WikipediaUnavailableException si Wikipédia ne répond pas et que le résumé
	 *         n'est pas en cache
	 */
	SummaryResponse getSummary(long pageId);

}
