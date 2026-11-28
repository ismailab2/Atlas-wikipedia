package fr.atlas.atlas.dto;

import fr.atlas.atlas.client.WikiPage;
import fr.atlas.atlas.persistence.entity.Article;

/**
 * Un article cité : un nœud à ajouter au graphe, non explorable si c'est une page d'homonymie.
 */
public record LinkDto(long pageId, String title, boolean disambiguation) {
    public static LinkDto from(WikiPage page){
        return new LinkDto(page.pageId(), page.title(), page.disambiguation());
    }

    /** Depuis la base (cache) : même structure pour le front que depuis Wikipédia. */
    public static LinkDto from(Article article){
        return new LinkDto(article.getPageId(), article.getTitle(), article.isDisambiguation());
    }
}