// Page principale : recherche, graphe Cytoscape et panneau de détails.
// Le graphe affiché est gardé ici, dans la page (ADR-04) : le backend est sans état.
import { api } from './api.js';

const $ = (id) => document.getElementById(id);

const cy = cytoscape({
	container: $('graph'),
	minZoom: 0.1,
	maxZoom: 3,
	// Avec des milliers de nœuds, ne pas redessiner les arcs pendant un zoom ou un déplacement.
	hideEdgesOnViewport: true,
	textureOnViewport: true,
	style: [
		{
			selector: 'node',
			style: {
				'label': 'data(title)',
				'width': 18,
				'height': 18,
				'background-color': '#94a3b8',
				'font-size': 11,
				'color': '#1f2328',
				'text-valign': 'bottom',
				'text-margin-y': 4,
				'text-wrap': 'ellipsis',
				'text-max-width': 120,
				'min-zoomed-font-size': 8,
			},
		},
		{ selector: 'node.explored', style: { 'background-color': '#2563eb', 'width': 26, 'height': 26 } },
		{
			selector: 'node.disambiguation',
			style: { 'background-color': '#fff', 'border-width': 2, 'border-style': 'dashed', 'border-color': '#94a3b8' },
		},
		{ selector: 'node:selected', style: { 'border-width': 4, 'border-color': '#f59e0b' } },
		{
			selector: 'edge',
			style: {
				'width': 1,
				'line-color': '#cbd5e1',
				'target-arrow-color': '#cbd5e1',
				'target-arrow-shape': 'triangle',
				'arrow-scale': 0.7,
				'curve-style': 'bezier',
			},
		},
	],
});

// ---------- Messages ----------

let statusTimer;
function showStatus(message, isError = false) {
	const status = $('status');
	status.textContent = message;
	status.classList.toggle('error', isError);
	status.hidden = false;
	clearTimeout(statusTimer);
	statusTimer = setTimeout(() => (status.hidden = true), isError ? 6000 : 2500);
}

function getErrorMessage(error) {
    const code = error.code?.toUpperCase() ?? '';
    switch (code) {
        case 'NETWORK_ERROR':
            return "Impossible de contacter le serveur Atlas. Vérifiez votre connexion Internet.";

        case 'ARTICLE_NOT_FOUND':
            return "Cet article Wikipédia n'existe pas ou n'est plus disponible.";

        case 'INVALID_RESPONSE':
            return "Le serveur a renvoyé une réponse invalide. Réessayez plus tard.";

        case 'VALIDATION_ERROR':
            return "La demande est invalide. Vérifiez les informations saisies.";

        case 'RATE_LIMITED':
            return "Trop de requêtes ont été effectuées. Patientez un instant avant de réessayer.";

        case 'HTTP_ERROR':
            if (error.status === 404) {
                return "La ressource demandée est introuvable.";
            }
            if (error.status === 429) {
                return "Trop de requêtes ont été effectuées. Réessayez dans un instant.";
            }
            if (error.status >= 500) {
                return "Le serveur Atlas rencontre un problème. Réessayez plus tard.";
            }
            break;
    }

    if (error.status >= 500) {
        return "Le serveur Atlas rencontre un problème. Réessayez plus tard.";
    }
    return "Une erreur est survenue pendant la récupération des données. Veuillez réessayer.";
}

function showError(error) {
    showStatus(getErrorMessage(error), true);
    console.error('Erreur API :', error);
}



let loadingCount = 0;
function showLoading(message = 'Chargement en cours...') {
    loadingCount++;
    $('loading-message').textContent = message;
    $('loading').hidden = false;
}

function hideLoading() {
    loadingCount = Math.max(0, loadingCount - 1);
    if (loadingCount === 0) {
        $('loading').hidden = true;
    }
}

// ---------- Graphe ----------

function nodeId(pageId) {
	return String(pageId);
}

function addNode(pageId, title, disambiguation) {
	const existing = cy.getElementById(nodeId(pageId));
	if (existing.nonempty()) {
		return existing;
	}
	const node = cy.add({ group: 'nodes', data: { id: nodeId(pageId), pageId, title, disambiguation } });
	if (disambiguation) {
		node.addClass('disambiguation');
	}
	return node;
}



// Nombre maximum de liens affichés par article
const MAX_LINKS_PER_ARTICLE = 50;

let currentLinksData = null;
let displayedLinkCount = 0;

// Mémorise les liens affichés pour chaque article
const articleLinksState = new Map();

/** Ajoute les liens visibles d'un article au graphe. */
function addLinks({ article, links }, count = MAX_LINKS_PER_ARTICLE) {
    const visibleLinks = links.slice(0, count);
    cy.batch(() => {
        addNode(article.pageId, article.title, false).addClass('explored');
        for (const link of visibleLinks) {
            if (link.pageId === article.pageId) continue;
            addNode(link.pageId, link.title, link.disambiguation);
            const edgeId = `${article.pageId}->${link.pageId}`;
            if (cy.getElementById(edgeId).empty()) {
                cy.add({
                    group: 'edges',
                    data: {
                        id: edgeId,
                        source: nodeId(article.pageId),
                        target: nodeId(link.pageId)
                    }
                });
            }
        }
    });

    cy.layout(layoutOptions()).run();
    fitGraph();
    updateGraphInfo();

    return {
        displayed: visibleLinks.filter(link => link.pageId !== article.pageId).length,
        omitted: links.length - count
    };
}

function updateLoadMoreButton(remaining) {
    const button = $('load-more-button');
    if (!button) return;

    button.hidden = remaining <= 0;
    button.textContent = `Voir plus (${remaining} restants)`;
}

function updateLoadLessButton() {
    const button = $('load-less-button');
    if (!button) return;

    button.hidden = displayedLinkCount <= MAX_LINKS_PER_ARTICLE;
}

/** Affiche 50 liens supplémentaires. */
function loadMoreLinks() {
    if (!currentLinksData) return;

    const articleId = currentLinksData.article.pageId;
    const previousCount = displayedLinkCount;
    displayedLinkCount = Math.min(currentLinksData.links.length, displayedLinkCount + MAX_LINKS_PER_ARTICLE);
    const result = addLinks(currentLinksData, displayedLinkCount);
    articleLinksState.set(articleId, displayedLinkCount);
    updateLoadMoreButton(result.omitted);
    updateLoadLessButton();
    showStatus(`${displayedLinkCount} liens affichés pour « ${currentLinksData.article.title} ».`);
}

/** Retire les 50 derniers liens de l'article courant. */
function loadLessLinks() {
    if (!currentLinksData) return;
    const articleId = currentLinksData.article.pageId;
    const oldLinks = currentLinksData.links.slice( 0, displayedLinkCount );
    // Réduire le nombre de liens affichés
    displayedLinkCount = Math.max(MAX_LINKS_PER_ARTICLE, displayedLinkCount - MAX_LINKS_PER_ARTICLE);
    articleLinksState.set(articleId, displayedLinkCount);
    const newLinks = currentLinksData.links.slice(0, displayedLinkCount);
    const newLinkIds = new Set(newLinks.map(link => nodeId(link.pageId)));
    cy.batch(() => {
        cy.edges()
            .filter(edge => edge.data('source') === nodeId(articleId))
            .remove();
        // Supprimer les sommets qui ne font plus partie des liens affichés
        for (const link of oldLinks) {
            if (link.pageId === articleId) continue;
            const id = nodeId(link.pageId);
            if (!newLinkIds.has(id)) {
                const node = cy.getElementById(id);
                // Ne supprimer que les sommets sans autre connexion
                if (node.nonempty() && node.connectedEdges().length === 0) {
                    node.remove();
                }
            }
        }

        // Recréer les arcs des liens conservés
        for (const link of newLinks) {
            if (link.pageId === articleId) continue;
            const edgeId = `${articleId}->${link.pageId}`;
            if (cy.getElementById(edgeId).empty()) {
                cy.add({
                    group: 'edges',
                    data: {
                        id: edgeId,
                        source: nodeId(articleId),
                        target: nodeId(link.pageId)
                    }
                });
            }
        }
    });

    // Recalculer la disposition
    cy.layout(layoutOptions()).run();
    fitGraph();
    updateGraphInfo();
    const remaining = currentLinksData.links.length - displayedLinkCount;
    updateLoadMoreButton(remaining);
    updateLoadLessButton();
    showStatus(`${displayedLinkCount} liens affichés pour « ${currentLinksData.article.title} ».`);
}

// Événements des boutons
$('load-more-button').addEventListener('click', loadMoreLinks);
$('load-less-button').addEventListener('click', loadLessLinks);

// cose place bien les nœuds, mais son temps de calcul explose (13 s pour 600 nœuds) et bloque la page :
// au-delà de ce seuil, on les place en cercles, les articles explorés au centre.
const COSE_MAX_NODES = 150;

function layoutOptions() {
	if (cy.nodes().length <= COSE_MAX_NODES) {
		return { name: 'cose', animate: false, nodeDimensionsIncludeLabels: true, fit: false };
	}
	return {
		name: 'concentric',
		animate: false,
		fit: false,
		minNodeSpacing: 10,
		concentric: (node) => (node.hasClass('explored') ? 2 : 1),
		levelWidth: () => 1,
	};
}

/** Recadre le graphe, sans trop zoomer quand il n'a que quelques nœuds. */
function fitGraph() {
	cy.fit(undefined, 40);
	if (cy.zoom() > 1.2) {
		cy.zoom(1.2);
		cy.center();
	}
}

function updateGraphInfo() {
	$('empty-state').hidden = cy.nodes().nonempty();
	$('graph-stats').textContent = cy.nodes().nonempty()
		? `${cy.nodes().length} articles · ${cy.edges().length} liens · ${cy.nodes('.explored').length} explorés`
		: '';
}

/** Nouvelle recherche : le graphe est remplacé. */
async function startFrom(pageId) {
    showLoading('Chargement de l’article Wikipédia...');
	try {
		const response = await api.links(pageId);
		cy.elements().remove();
		currentLinksData = response;
        displayedLinkCount = Math.min(MAX_LINKS_PER_ARTICLE, response.links.length);
        articleLinksState.clear();
        const result = addLinks(response, displayedLinkCount);
        updateLoadMoreButton(result.omitted);
        updateLoadLessButton();
		selectNode(response.article.pageId);
		showStatus(`${result.displayed} liens affichés, ` + `${result.omitted} liens masqués pour « ${response.article.title} ».`);
	} catch (error) {
		showError(error);
	} finally {
       hideLoading();
    }
}

/** Exploration d'un nœud : ses liens s'ajoutent au graphe existant. */
async function explore(pageId) {
    showLoading('Exploration des liens de l’article...');
    try {
        const response = await api.links(pageId);
        currentLinksData = response;
        displayedLinkCount = Math.min(MAX_LINKS_PER_ARTICLE, response.links.length);
        const result = addLinks(response, displayedLinkCount);
        articleLinksState.set(response.article.pageId, displayedLinkCount);
        updateLoadMoreButton(result.omitted);
        updateLoadLessButton();
        showStatus(`${result.displayed} liens affichés sur ${response.totalLinks} pour « ${response.article.title} ».`);
        selectNode(pageId);
    } catch (error) {
        showError(error);
    } finally {
      hideLoading();
    }
}

function selectNode(pageId) {
	const node = cy.getElementById(nodeId(pageId));
	cy.elements().unselect();
	node.select();
	openPanel(pageId);
}

cy.on('tap', 'node', (event) => openPanel(event.target.data('pageId')));
cy.on('dbltap', 'node', (event) => {
	const node = event.target;
	if (!node.data('disambiguation') && !node.hasClass('explored')) {
		explore(node.data('pageId'));
	}
});
$('fit-button').addEventListener('click', fitGraph);

// ---------- Panneau de détails ----------

let panelPageId = null;

async function openPanel(pageId) {
	panelPageId = pageId;
	const node = cy.getElementById(nodeId(pageId));
	setPanelVisible(true);
	$('panel-title').textContent = node.data('title') ?? '';
	$('panel-description').textContent = 'Chargement…';
	$('panel-extract').textContent = '';
	$('panel-image').hidden = true;
	$('wikipedia-link').hidden = true;
	updateExploreButton(node);

	try {
	    showLoading('Chargement des informations de l’article...');
		const summary = await api.summary(pageId);
		if (panelPageId !== pageId) {
			return; // l'utilisateur a cliqué sur un autre nœud entre-temps
		}
		$('panel-title').textContent = summary.title;
		$('panel-description').textContent = summary.description ?? '';
		$('panel-extract').textContent = summary.extract ?? 'Aucun résumé disponible pour cet article.';
		$('panel-warning').hidden = !summary.disambiguation;
		if (summary.thumbnailUrl) {
			$('panel-image').src = summary.thumbnailUrl;
			$('panel-image').hidden = false;
		}
		if (summary.wikipediaUrl) {
			$('wikipedia-link').href = summary.wikipediaUrl;
			$('wikipedia-link').hidden = false;
		}
	} catch (error) {
		$('panel-description').textContent = 'Impossible de charger les informations de cet article.';;
		showError(error);
	} finally {
         hideLoading();
    }
}

/** Le panneau change la largeur du graphe : Cytoscape doit le savoir pour recadrer. */
function setPanelVisible(visible) {
	if ($('panel').hidden === !visible) {
		return;
	}
	$('panel').hidden = !visible;
	// on attend que le navigateur ait placé le panneau avant de recadrer
	requestAnimationFrame(() => {
		cy.resize();
		fitGraph();
	});
}

function updateExploreButton(node) {
	const button = $('explore-button');
	const disambiguation = Boolean(node.data('disambiguation'));
	$('panel-warning').hidden = !disambiguation;
	button.disabled = disambiguation || node.hasClass('explored');
	button.textContent = node.hasClass('explored') ? 'Déjà exploré' : 'Explorer ce nœud';
}

$('explore-button').addEventListener('click', () => explore(panelPageId));
$('panel-close').addEventListener('click', () => {
	setPanelVisible(false);
	cy.elements().unselect();
	panelPageId = null;
});

// ---------- Recherche ----------

const input = $('search-input');
const suggestions = $('suggestions');
let searchTimer;
let searchVersion = 0;

function hideSuggestions() {
	clearTimeout(searchTimer);
	// Une réponse réseau encore en route ne doit pas rouvrir la liste.
	searchVersion++;
	suggestions.hidden = true;
	input.setAttribute('aria-expanded', 'false');
	input.removeAttribute('aria-activedescendant');
	for (const item of suggestions.querySelectorAll('[role="option"]')) {
		item.classList.remove('active');
		item.setAttribute('aria-selected', 'false');
	}
}

input.addEventListener('input', () => {
	hideSuggestions();
	const query = input.value.trim();
	if (query.length < 2) {
		return;
	}
	const version = searchVersion;
	searchTimer = setTimeout(() => search(query, version), 600);
});

async function search(query, version) {
    if (typeof showLoading === 'function') {
        showLoading('Recherche sur Wikipédia...');
    }
	try {
		const { results } = await api.search(query);
		if (version !== searchVersion) {
			return; // la saisie a changé ou les suggestions ont été fermées
		}
		renderSuggestions(results);
		if (results.length === 0) {
            showStatus(`Aucun article trouvé pour « ${query} ». Essayez un autre terme.`);
        }
	} catch (error) {
		if (version === searchVersion) {
			showError(error);
		}
	} finally {
        if (typeof hideLoading === 'function') {
             hideLoading();
        }
    }
}

function renderSuggestions(results) {
	suggestions.replaceChildren();
	if (results.length === 0) {
		const empty = document.createElement('li');
		empty.className = 'empty';
		empty.textContent = 'Aucun article trouvé.';
		suggestions.append(empty);
	}
	for (const result of results) {
		const item = document.createElement('li');
		item.id = `suggestion-${suggestions.children.length}`;
		item.setAttribute('role', 'option');
		item.setAttribute('aria-label', result.title);
		item.setAttribute('aria-selected', 'false');
		const title = document.createElement('span');
		title.className = 'title';
		title.textContent = result.title;
		const description = document.createElement('span');
		description.className = 'description';
		description.textContent = result.description ?? '';
		item.append(title, description);
		item.addEventListener('click', () => chooseSuggestion(result));
		suggestions.append(item);
	}
	suggestions.hidden = false;
	input.setAttribute('aria-expanded', 'true');
}

function chooseSuggestion(result) {
	hideSuggestions();
	input.value = result.title;
	startFrom(result.pageId);
}

input.addEventListener('keydown', (event) => {
	// Ne pas interrompre la composition d'un caractère avec un clavier multilingue.
	if (event.isComposing) {
		return;
	}
	if (event.key === 'Escape' || event.key === 'Tab') {
		hideSuggestions();
		return;
	}
	if (suggestions.hidden) {
		return;
	}
	const items = suggestions.querySelectorAll('[role="option"]');
	if (items.length === 0) {
		return;
	}

	let selectedIndex = -1; // -1 signifie qu'aucune suggestion n'est sélectionnée.
	for (let index = 0; index < items.length; index++) {
		if (items[index].classList.contains('active')) {
			selectedIndex = index;
			break;
		}
	}

	if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
		// Les flèches déplacent la sélection, sans déplacer le curseur dans le texte.
		event.preventDefault();
		let nextIndex = selectedIndex;

		if (event.key === 'ArrowDown') {
			nextIndex++;
			if (nextIndex >= items.length) {
				nextIndex = 0;
			}
		} else {
			nextIndex--;
			if (nextIndex < 0) {
				nextIndex = items.length - 1;
			}
		}

		for (let index = 0; index < items.length; index++) {
			const isSelected = index === nextIndex;
			items[index].classList.toggle('active', isSelected);
			items[index].setAttribute('aria-selected', String(isSelected));
		}
		input.setAttribute('aria-activedescendant', items[nextIndex].id);
		items[nextIndex].scrollIntoView({ block: 'nearest' });
	}

	if (event.key === 'Enter') {
		event.preventDefault();
		if (selectedIndex === -1) {
			selectedIndex = 0;
		}
		items[selectedIndex].click();
	}
});

document.addEventListener('click', (event) => {
	if (!event.target.closest('.search')) {
		hideSuggestions();
	}
});

updateGraphInfo();
