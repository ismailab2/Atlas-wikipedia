package fr.atlas.atlas.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.atlas.atlas.dto.ApiError;
import fr.atlas.atlas.exception.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Limite le nombre de requêtes à l'API par adresse IP et par minute, pour qu'un client ne puisse ni saturer le
 * serveur ni lui faire bombarder Wikipédia (qui bloquerait alors Atlas pour tout le monde).
 *
 * <p>Fenêtre fixe d'une minute : chaque adresse a un compteur, remis à zéro à chaque nouvelle minute. Au-delà de la
 * limite, la réponse est {@code 429} avec un en-tête {@code Retry-After} et le format d'erreur habituel.
 *
 * <p>L'adresse est celle de la connexion ({@code getRemoteAddr}), jamais un en-tête {@code X-Forwarded-For} que le
 * client pourrait inventer. Derrière un reverse proxy, c'est à Spring de la corriger
 * ({@code server.forward-headers-strategy}).
 *
 * <p>Les compteurs sont en mémoire : ils suffisent pour une seule instance de l'application.
 */
public class RateLimitFilter extends OncePerRequestFilter {

	private static final long WINDOW_MILLIS = 60_000;
	private static final Pattern LINKS_PATH = Pattern.compile("^/api/articles/[^/]+/links$");

	private final RateLimitProperties properties;
	private final ObjectMapper objectMapper;
	private final Clock clock;
	private final Map<String, Window> windows = new ConcurrentHashMap<>();
	/** Début de la dernière minute pour laquelle les vieux compteurs ont été retirés. */
	private volatile long purgedWindowStart;

	/** Compteur d'une adresse pour une minute donnée ({@code start} en millisecondes). */
	private record Window(long start, AtomicInteger requests, AtomicInteger links) {
	}

	public RateLimitFilter(RateLimitProperties properties, ObjectMapper objectMapper, Clock clock) {
		this.properties = properties;
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !properties.enabled() || !request.getRequestURI().startsWith("/api/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		long now = clock.millis();
		long windowStart = now - now % WINDOW_MILLIS;
		Window window = currentWindow(request.getRemoteAddr(), windowStart);

		boolean tooMany = window.requests().incrementAndGet() > properties.requestsPerMinute();
		if (!tooMany && LINKS_PATH.matcher(request.getRequestURI()).matches()) {
			tooMany = window.links().incrementAndGet() > properties.linksPerMinute();
		}
		if (tooMany) {
			reject(response, windowStart + WINDOW_MILLIS - now);
			return;
		}
		chain.doFilter(request, response);
	}

	/**
	 * Le compteur de l'adresse pour la minute en cours. Au début de chaque minute, les compteurs des minutes passées
	 * sont retirés : la table ne garde que les adresses actives.
	 */
	private Window currentWindow(String address, long windowStart) {
		if (windowStart > purgedWindowStart) {
			purgedWindowStart = windowStart;
			windows.values().removeIf(other -> other.start() < windowStart);
		}
		return windows.compute(address, (key, existing) -> existing != null && existing.start() == windowStart
				? existing
				: new Window(windowStart, new AtomicInteger(), new AtomicInteger()));
	}

	/** Nombre d'adresses suivies en ce moment ; pour les tests. */
	int trackedAddresses() {
		return windows.size();
	}

	private void reject(HttpServletResponse response, long millisUntilReset) throws IOException {
		ErrorCode code = ErrorCode.TOO_MANY_REQUESTS;
		response.setStatus(code.status().value());
		response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(Math.max(1, (millisUntilReset + 999) / 1000)));
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		objectMapper.writeValue(response.getWriter(),
				new ApiError(code.name(), "Trop de requêtes. Réessayez dans une minute."));
	}

}
