package fr.atlas.atlas.dto;

import fr.atlas.atlas.client.WikiPage;

/**
 * Un article cité : un nœud à ajouter au graphe, non explorable si c'est une page d'homonymie.
 */
public record LinkDto(long pageId, String title, boolean disambiguation) {
    public static LinkDto from(WikiPage page){
        return new LinkDto(page.pageId(), page.title(), page.disambiguation());
    }
}
