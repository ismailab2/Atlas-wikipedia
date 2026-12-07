// Appels au backend Atlas. Le navigateur ne parle qu'à notre API, jamais directement à Wikipédia (ADR-02).

/** Erreur renvoyée par l'API, au format { code, message }. */
export class ApiError extends Error {
	constructor(code, message) {
		super(message);
		this.code = code;
	}
}

async function request(url, options = {}) {
	let response;
	try {
		response = await fetch(url, { headers: { Accept: 'application/json' }, ...options });
	} catch {
		throw new ApiError('NETWORK_ERROR', 'Le serveur Atlas ne répond pas.');
	}
	const body = await response.json().catch(() => null);
	if (!response.ok) {
		throw new ApiError(body?.code ?? 'INTERNAL_ERROR', body?.message ?? `Erreur ${response.status}`);
	}
	// Une réponse « réussie » sans JSON (page d'un proxy, réponse coupée) ne doit pas faire planter l'appelant.
	if (body === null) {
		throw new ApiError('INTERNAL_ERROR', 'Réponse illisible du serveur.');
	}
	return body;
}

function post(url, payload) {
	return request(url, {
		method: 'POST',
		headers: { Accept: 'application/json', 'Content-Type': 'application/json' },
		body: JSON.stringify(payload),
	});
}

export const api = {
	// Suggestions pendant la saisie (titres qui commencent par query).
	search: (query, limit = 10) => request(`/api/search/suggestions?q=${encodeURIComponent(query)}&limit=${limit}`),
	// Article dont le titre est exactement title (redirections suivies).
	find: (title) => request(`/api/search?q=${encodeURIComponent(title)}&limit=1`),
	links: (pageId) => request(`/api/articles/${pageId}/links`),
	summary: (pageId) => request(`/api/articles/${pageId}/summary`),
	path: (from, to, explored) => post('/api/analysis/path', { from, to, explored }),
	communities: (explored) => post('/api/analysis/communities', { explored }),
};
