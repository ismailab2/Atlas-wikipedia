package fr.atlas.atlas.dto;

/**
 * Un article désigné par son identifiant et son titre (en-tête des liens, étapes d'un chemin).
 */
public record ArticleRef(long pageId, String title) {
}
