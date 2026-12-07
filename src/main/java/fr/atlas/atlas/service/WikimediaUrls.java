package fr.atlas.atlas.service;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;

/**
 * Filtre les liens renvoyés au navigateur (image d'un article, lien « Lire sur Wikipédia »).
 *
 * <p>Ces liens viennent de Wikipédia puis passent par la base : on ne les renvoie que s'ils sont en {@code https} et
 * pointent vers Wikipédia ou Wikimedia. Un lien {@code javascript:…} placé dans un {@code href} exécuterait du code
 * au clic ; un lien vers un autre site pourrait mener l'utilisateur ailleurs à son insu.
 */
final class WikimediaUrls {

	private static final List<String> ALLOWED_DOMAINS = List.of("wikipedia.org", "wikimedia.org");

	private WikimediaUrls() {
	}

	/**
	 * Postcondition : le résultat est {@code null}, ou une URL {@code https} dont l'hôte est {@code wikipedia.org},
	 * {@code wikimedia.org} ou l'un de leurs sous-domaines.
	 *
	 * @param url lien à vérifier, éventuellement {@code null}
	 * @return {@code url} s'il est sûr, sinon {@code null}
	 */
	static String safe(String url) {
		if (url == null) {
			return null;
		}
		try {
			URI uri = new URI(url);
			String host = uri.getHost();
			if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null || uri.getRawUserInfo() != null) {
				return null;
			}
			String lowerHost = host.toLowerCase(Locale.ROOT);
			boolean allowed = ALLOWED_DOMAINS.stream()
					.anyMatch(domain -> lowerHost.equals(domain) || lowerHost.endsWith("." + domain));
			return allowed ? url : null;
		} catch (URISyntaxException invalid) {
			return null;
		}
	}

}
