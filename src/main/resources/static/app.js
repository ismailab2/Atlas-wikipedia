// Page principale : recherche, graphe Cytoscape et panneau de détails.
// Le graphe affiché est gardé ici, dans la page (ADR-04) : le backend est sans état.
import { api } from './api.js';

const $ = (id) => document.getElementById(id);

const cy = cytoscape({
	container: $('graph'),
	minZoom: 0.1,
	maxZoom: 3,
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

function showError(error) {
	showStatus(error.message ?? 'Erreur inattendue.', true);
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

/** Ajoute un article exploré et ses liens ; pas de doublon de nœud ni d'arc. */
function addLinks({ article, links }) {
	cy.batch(() => {
		addNode(article.pageId, article.title, false).addClass('explored');
		for (const link of links) {
			if (link.pageId === article.pageId) {
				continue;
			}
			addNode(link.pageId, link.title, link.disambiguation);
			const edgeId = `${article.pageId}->${link.pageId}`;
			if (cy.getElementById(edgeId).empty()) {
				cy.add({ group: 'edges', data: { id: edgeId, source: nodeId(article.pageId), target: nodeId(link.pageId) } });
			}
		}
	});
	cy.layout({ name: 'cose', animate: false, nodeDimensionsIncludeLabels: true, fit: false }).run();
	fitGraph();
	updateGraphInfo();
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
	try {
		const response = await api.links(pageId);
		cy.elements().remove();
		addLinks(response);
		selectNode(response.article.pageId);
	} catch (error) {
		showError(error);
	}
}

/** Exploration d'un nœud : ses liens s'ajoutent au graphe existant. */
async function explore(pageId) {
	try {
		const response = await api.links(pageId);
		addLinks(response);
		showStatus(`${response.totalLinks} liens ajoutés pour « ${response.article.title} ».`);
		selectNode(pageId);
	} catch (error) {
		showError(error);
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
		$('panel-description').textContent = '';
		showError(error);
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
let lastQuery = '';

input.addEventListener('input', () => {
	clearTimeout(searchTimer);
	const query = input.value.trim();
	if (query.length < 2) {
		suggestions.hidden = true;
		return;
	}
	searchTimer = setTimeout(() => search(query), 600);
});

async function search(query) {
	lastQuery = query;
	try {
		const { results } = await api.search(query);
		if (query !== lastQuery) {
			return; // une recherche plus récente est en cours
		}
		renderSuggestions(results);
	} catch (error) {
		showError(error);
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
		item.setAttribute('role', 'option');
		item.setAttribute('aria-label', result.title);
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
}

function chooseSuggestion(result) {
	suggestions.hidden = true;
	input.value = result.title;
	startFrom(result.pageId);
}

input.addEventListener('keydown', (event) => {
	if (event.key === 'Escape') {
		suggestions.hidden = true;
	}
	if (event.key === 'Enter') {
		suggestions.querySelector('li[role="option"]')?.click();
	}
});

document.addEventListener('click', (event) => {
	if (!event.target.closest('.search')) {
		suggestions.hidden = true;
	}
});

updateGraphInfo();
