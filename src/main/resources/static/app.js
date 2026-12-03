// Page principale : recherche, graphe Cytoscape, panneau de détails, plus court chemin et communautés.
// Le graphe affiché est gardé ici, dans la page (ADR-04) : le backend est sans état.
import { api } from './api.js';

const $ = (id) => document.getElementById(id);

// Couleur des chemins surlignés ; reprise dans style.css pour la légende.
const PATH_COLOR = '#f97316';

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
		{ selector: 'node.start', style: { 'shape': 'star', 'width': 38, 'height': 38 } },
		{
			selector: 'node.disambiguation',
			style: { 'background-color': '#fff', 'border-width': 2, 'border-style': 'dashed', 'border-color': '#94a3b8' },
		},
		// Communautés : la couleur de la communauté remplace celle du type de nœud.
		{ selector: 'node[communityColor]', style: { 'background-color': 'data(communityColor)' } },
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
		{ selector: '.faded', style: { 'opacity': 0.12 } },
		{ selector: 'node.path', style: { 'border-width': 5, 'border-color': PATH_COLOR, 'z-index': 10 } },
		{
			selector: 'edge.path',
			style: { 'width': 4, 'line-color': PATH_COLOR, 'target-arrow-color': PATH_COLOR, 'z-index': 10 },
		},
		{ selector: 'node.route-from', style: { 'border-width': 5, 'border-color': '#16a34a' } },
		{ selector: 'node.route-to', style: { 'border-width': 5, 'border-color': '#dc2626' } },
		{ selector: 'node:selected', style: { 'border-width': 4, 'border-color': '#f59e0b' } },
	],
});

// ---------- Messages ----------

let statusTimer;

function showStatus(message, isError = false) {
	const status = $('status');
	status.textContent = message;
	status.classList.toggle('error', isError);
	status.classList.remove('loading');
	status.hidden = false;
	clearTimeout(statusTimer);
	statusTimer = setTimeout(() => (status.hidden = true), isError ? 6000 : 2500);
}

function showError(error) {
	showStatus(error.message ?? 'Erreur inattendue.', true);
}

/** Message qui reste affiché pendant une requête, jusqu'au message suivant ou à {@link hideStatus}. */
function showLoading(message) {
	const status = $('status');
	clearTimeout(statusTimer);
	status.textContent = message;
	status.classList.remove('error');
	status.classList.add('loading');
	status.hidden = false;
}

function hideStatus() {
	clearTimeout(statusTimer);
	$('status').hidden = true;
}

// ---------- Graphe ----------

function nodeId(pageId) {
	return String(pageId);
}

function edgeId(source, target) {
	return `${source}->${target}`;
}

function exploredPageIds() {
	return cy.nodes('.explored').map((node) => node.data('pageId'));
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
			const id = edgeId(article.pageId, link.pageId);
			if (cy.getElementById(id).empty()) {
				cy.add({ group: 'edges', data: { id, source: nodeId(article.pageId), target: nodeId(link.pageId) } });
			}
		}
	});
	cy.layout(layoutOptions()).run();
	fitGraph();
	updateGraphInfo();
}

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
	const empty = cy.nodes().empty();
	$('empty-state').hidden = !empty;
	$('legend').hidden = empty;
	$('communities-button').disabled = empty;
	$('graph-stats').textContent = empty
		? ''
		: `${cy.nodes().length} articles · ${cy.edges().length} liens · ${cy.nodes('.explored').length} explorés`;
}

/** Nouvelle recherche : le graphe est remplacé, ainsi que le chemin et les communautés affichés. */
async function startFrom(pageId) {
	showLoading('Chargement des liens…');
	try {
		const response = await api.links(pageId);
		clearRoute();
		hideCommunities();
		cy.elements().remove();
		addLinks(response);
		cy.getElementById(nodeId(response.article.pageId)).addClass('start');
		hideStatus();
		selectNode(response.article.pageId);
	} catch (error) {
		showError(error);
	}
}

// Articles dont les liens sont en cours de chargement : un double clic ne relance pas la requête.
const loadingPageIds = new Set();

/** Exploration d'un nœud : ses liens s'ajoutent au graphe existant. */
async function explore(pageId) {
	if (loadingPageIds.has(pageId)) {
		return;
	}
	loadingPageIds.add(pageId);
	refreshPanelButtons();
	const title = cy.getElementById(nodeId(pageId)).data('title');
	showLoading(`Chargement des liens de « ${title} »…`);
	try {
		const response = await api.links(pageId);
		addLinks(response);
		showStatus(`${response.totalLinks} liens ajoutés pour « ${response.article.title} ».`);
		selectNode(pageId);
		refreshAnalyses();
	} catch (error) {
		showError(error);
	} finally {
		loadingPageIds.delete(pageId);
		refreshPanelButtons();
	}
}

/** Le graphe a changé : le chemin et les communautés affichés sont recalculés. */
function refreshAnalyses() {
	if (route.from !== null && route.to !== null) {
		showPath();
	}
	if (communitiesShown) {
		// sans message de chargement, pour laisser visible « N liens ajoutés »
		showCommunities(false);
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
	refreshPanelButtons();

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

/** Met à jour les boutons du panneau selon le nœud affiché : exploré, homonymie, chargement en cours. */
function refreshPanelButtons() {
	if (panelPageId === null) {
		return;
	}
	const node = cy.getElementById(nodeId(panelPageId));
	const disambiguation = Boolean(node.data('disambiguation'));
	const explored = node.hasClass('explored');
	const loading = loadingPageIds.has(panelPageId);
	$('panel-warning').hidden = !disambiguation;

	const exploreButton = $('explore-button');
	exploreButton.disabled = disambiguation || explored || loading;
	exploreButton.textContent = loading ? 'Chargement…' : explored ? 'Déjà exploré' : 'Explorer ce nœud';

	// Un chemin part d'un article exploré : on ne connaît pas les liens des autres.
	const fromButton = $('route-from-button');
	fromButton.disabled = !explored;
	fromButton.title = explored ? '' : 'Explorez d\'abord cet article pour connaître ses liens.';
}

$('explore-button').addEventListener('click', () => explore(panelPageId));
$('panel-close').addEventListener('click', () => {
	setPanelVisible(false);
	cy.elements().unselect();
	panelPageId = null;
});

// ---------- Plus court chemin (US-32) ----------

const route = { from: null, to: null };
// Incrémenté à chaque nouveau calcul : une réponse arrivée trop tard est ignorée.
let routeVersion = 0;

function titleOf(pageId) {
	return cy.getElementById(nodeId(pageId)).data('title') ?? String(pageId);
}

/** Choisit le départ ({@code 'from'}) ou l'arrivée ({@code 'to'}) du chemin, puis le calcule si les deux sont connus. */
function setRouteEnd(end, pageId) {
	cy.nodes(`.route-${end}`).removeClass(`route-${end}`);
	route[end] = pageId;
	cy.getElementById(nodeId(pageId)).addClass(`route-${end}`);
	renderRoute();
	if (route.from !== null && route.to !== null) {
		showPath();
	}
}

function renderRoute() {
	const chosen = route.from !== null || route.to !== null;
	$('route').hidden = !chosen;
	$('route-from').textContent = route.from === null ? '—' : titleOf(route.from);
	$('route-to').textContent = route.to === null ? '—' : titleOf(route.to);
	if (route.from === null || route.to === null) {
		$('route-result').textContent = route.from === null
			? 'Choisissez un départ.'
			: 'Choisissez une arrivée.';
	}
}

async function showPath() {
	const version = ++routeVersion;
	cy.elements('.path').removeClass('path');
	$('route-result').textContent = 'Calcul du chemin…';
	try {
		const result = await api.path(route.from, route.to, exploredPageIds());
		if (version !== routeVersion) {
			return; // le départ, l'arrivée ou le graphe ont changé entre-temps
		}
		if (!result.found) {
			$('route-result').textContent = result.message;
			return;
		}
		highlightPath(result.path.map((step) => step.pageId));
		const clicks = result.length <= 1 ? `${result.length} clic` : `${result.length} clics`;
		$('route-result').textContent = `${clicks} : ${result.path.map((step) => step.title).join(' → ')}`;
	} catch (error) {
		if (version === routeVersion) {
			$('route-result').textContent = '';
			showError(error);
		}
	}
}

function highlightPath(pageIds) {
	cy.batch(() => {
		pageIds.forEach((pageId, index) => {
			cy.getElementById(nodeId(pageId)).addClass('path');
			if (index > 0) {
				cy.getElementById(edgeId(pageIds[index - 1], pageId)).addClass('path');
			}
		});
	});
}

function clearRoute() {
	routeVersion++;
	route.from = null;
	route.to = null;
	cy.elements('.path, .route-from, .route-to').removeClass('path route-from route-to');
	renderRoute();
}

$('route-from-button').addEventListener('click', () => setRouteEnd('from', panelPageId));
$('route-to-button').addEventListener('click', () => setRouteEnd('to', panelPageId));
$('route-clear').addEventListener('click', clearRoute);

// ---------- Communautés (US-35, US-36) ----------

// Une couleur par communauté, dans l'ordre (de la plus grande à la plus petite) ; les suivantes sont grises.
const COMMUNITY_COLORS = ['#2563eb', '#dc2626', '#16a34a', '#9333ea', '#ea580c',
	'#0891b2', '#db2777', '#65a30d', '#ca8a04', '#4f46e5'];
const OTHER_COMMUNITY_COLOR = '#94a3b8';

let communitiesShown = false;
let communitiesVersion = 0;

function communityColor(index) {
	return COMMUNITY_COLORS[index] ?? OTHER_COMMUNITY_COLOR;
}

async function showCommunities(withLoadingMessage = true) {
	const version = ++communitiesVersion;
	communitiesShown = true;
	$('communities-button').setAttribute('aria-pressed', 'true');
	if (withLoadingMessage) {
		showLoading('Calcul des communautés…');
	}
	try {
		const result = await api.communities(exploredPageIds());
		if (version !== communitiesVersion) {
			return;
		}
		const communities = result.communities.map((community, index) => ({
			...community,
			color: communityColor(index),
			nodes: cy.collection(community.pageIds.map((pageId) => cy.getElementById(nodeId(pageId)))),
		}));
		colorCommunities(communities);
		renderCommunityList(result.method, communities);
		if (withLoadingMessage) {
			hideStatus();
		}
	} catch (error) {
		if (version === communitiesVersion) {
			showError(error);
		}
	}
}

function colorCommunities(communities) {
	cy.batch(() => {
		cy.nodes().removeData('communityColor').removeClass('faded');
		cy.edges().removeClass('faded');
		for (const community of communities) {
			community.nodes.data('communityColor', community.color);
		}
	});
}

/** Nom d'une communauté : ses articles explorés les plus reliés, sinon son plus gros article. */
function communityName(community) {
	const explored = community.nodes.filter('.explored').sort((a, b) => b.degree() - a.degree());
	const named = explored.nonempty() ? explored : community.nodes.sort((a, b) => b.degree() - a.degree());
	const titles = named.slice(0, 3).map((node) => node.data('title'));
	return named.length > 3 ? `${titles.join(', ')}…` : titles.join(', ');
}

function renderCommunityList(method, communities) {
	const count = communities.length === 1 ? '1 communauté' : `${communities.length} communautés`;
	$('communities-method').textContent = `${count} · ${method}`;
	const list = $('community-list');
	list.replaceChildren();
	for (const community of communities) {
		const item = document.createElement('li');
		const button = document.createElement('button');
		button.type = 'button';
		const swatch = document.createElement('span');
		swatch.className = 'swatch';
		swatch.style.background = community.color;
		const name = document.createElement('span');
		name.className = 'name';
		name.textContent = communityName(community);
		const size = document.createElement('span');
		size.className = 'size';
		size.textContent = `${community.pageIds.length} articles`;
		button.append(swatch, name, size);
		button.addEventListener('click', () => focusCommunity(community));
		item.append(button);
		list.append(item);
	}
	$('communities').hidden = false;
}

/** Zoome sur une communauté et estompe le reste du graphe (US-36). */
function focusCommunity(community) {
	cy.batch(() => {
		cy.elements().addClass('faded');
		community.nodes.removeClass('faded');
		community.nodes.edgesWith(community.nodes).removeClass('faded');
	});
	cy.animate({ fit: { eles: community.nodes, padding: 40 } }, { duration: 400 });
}

function showAllCommunities() {
	cy.elements().removeClass('faded');
	fitGraph();
}

function hideCommunities() {
	communitiesVersion++;
	communitiesShown = false;
	$('communities-button').setAttribute('aria-pressed', 'false');
	$('communities').hidden = true;
	cy.batch(() => {
		cy.nodes().removeData('communityColor');
		cy.elements().removeClass('faded');
	});
}

$('communities-button').addEventListener('click', () => (communitiesShown ? hideCommunities() : showCommunities(true)));
$('communities-all').addEventListener('click', showAllCommunities);
$('communities-close').addEventListener('click', hideCommunities);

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
	try {
		const { results } = await api.search(query);
		if (version !== searchVersion) {
			return; // la saisie a changé ou les suggestions ont été fermées
		}
		renderSuggestions(results);
	} catch (error) {
		if (version === searchVersion) {
			showError(error);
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
