package fr.atlas.atlas.exception;

/**
 * L'article n'existe pas sur Wikipédia.
 */
public class ArticleNotFoundException extends AtlasException {

	public ArticleNotFoundException(long pageId) {
		super(ErrorCode.ARTICLE_NOT_FOUND, "Cet article n'existe pas sur Wikipédia (pageId " + pageId + ").");
	}
	public ArticleNotFoundException(String title) {
		super(ErrorCode.ARTICLE_NOT_FOUND, "Cet article n'existe pas sur Wikipédia (« " + title + " »).");
	}

}
