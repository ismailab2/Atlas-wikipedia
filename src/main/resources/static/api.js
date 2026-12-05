// Appels au backend Atlas. Le navigateur ne parle qu'à notre API, jamais directement à Wikipédia (ADR-02).

/** Erreur renvoyée par l'API, au format { code, message }. */

/** Erreur renvoyée par l'API Atlas. */
export class ApiError extends Error {
    constructor(code, message, status = null) {
        super(message);
        this.name = 'ApiError';
        this.code = code;
        this.status = status;
    }
}

async function request(url, options = {}) {
    let response;

    try {
        response = await fetch(url, {
            headers: { Accept: 'application/json' },
            ...options
        });
    } catch {
        throw new ApiError(
            'NETWORK_ERROR',
            'Le serveur Atlas ne répond pas.'
        );
    }

    const body = await response.json().catch(() => null);

    if (!response.ok) {
        throw new ApiError(
            body?.code ?? 'HTTP_ERROR',
            body?.message ?? `Erreur HTTP ${response.status}`,
            response.status
        );
    }

    if (body === null) {
        throw new ApiError(
            'INVALID_RESPONSE',
            'Le serveur a renvoyé une réponse invalide.',
            response.status
        );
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
	search: (query, limit = 10) => request(`/api/search/suggestions?q=${encodeURIComponent(query)}&limit=${limit}`),
	links: (pageId) => request(`/api/articles/${pageId}/links`),
	summary: (pageId) => request(`/api/articles/${pageId}/summary`),
	path: (from, to, explored) => post('/api/analysis/path', { from, to, explored }),
	communities: (explored) => post('/api/analysis/communities', { explored }),
};
