package fr.atlas.atlas.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Ajoute les en-têtes de sécurité à toutes les réponses, pages comme API.
 *
 * <p>La politique de contenu (CSP) n'autorise que les fichiers servis par Atlas, plus les images de Wikimedia. Même si
 * un script réussissait à s'injecter dans la page, le navigateur refuserait de l'exécuter ou d'envoyer des données
 * ailleurs. La page ne contient aucun script ni style écrit directement dans le HTML, ce qui permet une politique
 * stricte.
 *
 * <p>L'interface Swagger, elle, injecte ses propres styles : elle a une politique un peu plus souple, limitée à ses
 * chemins.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityHeadersFilter extends OncePerRequestFilter {

	/**
	 * Empreinte de la seule règle CSS que Cytoscape écrit lui-même dans la page au démarrage :
	 * {@code .__________cytoscape_container { position: relative; }}. Autoriser cette empreinte, et non tous les
	 * styles en ligne, garde la politique stricte.
	 */
	private static final String CYTOSCAPE_STYLE_HASH = "'sha256-pgvDUBa4IjFA2yuSJ2cqcyxmNYJMborsd0ORcRv9vw8='";

	/** Politique de la page Atlas et de l'API. Les images des articles viennent de upload. et thumb.wikimedia.org. */
	static final String CONTENT_SECURITY_POLICY = String.join("; ",
			"default-src 'self'",
			"script-src 'self'",
			"style-src 'self' " + CYTOSCAPE_STYLE_HASH,
			"img-src 'self' data: https://*.wikimedia.org",
			"connect-src 'self'",
			"object-src 'none'",
			"base-uri 'self'",
			"form-action 'self'",
			"frame-ancestors 'none'");

	/** Politique de Swagger UI, qui a besoin de styles écrits directement dans la page. */
	static final String SWAGGER_CONTENT_SECURITY_POLICY = CONTENT_SECURITY_POLICY
			.replace("style-src 'self' " + CYTOSCAPE_STYLE_HASH, "style-src 'self' 'unsafe-inline'");

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		boolean swagger = request.getRequestURI().startsWith("/swagger-ui");
		response.setHeader("Content-Security-Policy",
				swagger ? SWAGGER_CONTENT_SECURITY_POLICY : CONTENT_SECURITY_POLICY);
		// Le navigateur ne doit pas deviner le type d'un fichier (un texte pris pour un script).
		response.setHeader("X-Content-Type-Options", "nosniff");
		// Aucun site ne peut afficher Atlas dans une iframe (clickjacking) ; doublé par frame-ancestors.
		response.setHeader("X-Frame-Options", "DENY");
		// Les images et liens vers Wikimedia ne transmettent pas l'adresse de la page.
		response.setHeader("Referrer-Policy", "no-referrer");
		response.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
		response.setHeader("Cross-Origin-Opener-Policy", "same-origin");
		chain.doFilter(request, response);
	}

}
