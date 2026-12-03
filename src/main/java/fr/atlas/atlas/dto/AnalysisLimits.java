package fr.atlas.atlas.dto;

/**
 * Bornes des requêtes d'analyse. Le front n'est pas une garantie : sans ces bornes, un client peut envoyer une liste
 * énorme et faire tomber la requête SQL (PostgreSQL refuse plus de 65 535 paramètres) ou monopoliser le serveur.
 */
public final class AnalysisLimits {

	/**
	 * Nombre maximal d'articles explorés par requête. Une session normale en compte une dizaine ; 500 laisse une très
	 * large marge sans rendre la requête coûteuse.
	 */
	public static final int MAX_EXPLORED = 500;

	private AnalysisLimits() {
	}

}
