package fr.atlas.atlas.client;

/**
 * Un article décrit par : identifiant, vrai titre (redirections résolues), homonymie.
 */
public record WikiPage(long pageId, String title, boolean disambiguation) {
}
