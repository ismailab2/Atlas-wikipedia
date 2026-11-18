package fr.atlas.atlas.dto;

/**
 * Un article cité : un nœud à ajouter au graphe, non explorable si c'est une page d'homonymie.
 */
public record LinkDto(long pageId, String title, boolean disambiguation) {
}
