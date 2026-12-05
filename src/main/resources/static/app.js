// Page principale : recherche, graphe Cytoscape, panneau de détails, plus court chemin et communautés.
// Le graphe affiché est gardé ici, dans la page (ADR-04) : le backend est sans état.
import { api } from './api.js';

const $ = (id) => document.getElementById(id);

// Couleur des chemins surlignés ; reprise dans style.css pour la légende.
const PATH_COLOR = '#f97316';

// Polices des titres dans les nœuds ; au-delà de LABEL_MAX_WIDTH pixels, le titre est coupé par « … ».
const LEAF_FONT = { size: 11, weight: 'normal' };
const EXPLORED_FONT = { size: 13, weight: 'bold' };
const LABEL_MAX_WIDTH = 160;

const measureContext = document.createElement('canvas').getContext('2d');

/** Largeur du titre affiché dans le nœud, pour dimensionner le nœud à sa mesure. */
function labelWidth(node, font) {
	measureContext.font = `${font.weight} ${font.size}px system-ui, -apple-system, "Segoe UI", sans-serif`;
	return Math.min(measureContext.measureText(node.data('title') ?? '').width, LABEL_MAX_WIDTH);
}

const cy = cytoscape({
	container: $('graph'),
	minZoom: 0.1,
	maxZoom: 3,
	// Avec des milliers de nœuds, ne pas redessiner les arcs pendant un zoom ou un déplacement.
	hideEdgesOnViewport: true,
	textureOnViewport: true,
	style: [
		// Chaque nœud est une étiquette : le titre est écrit dedans, et sa largeur suit la longueur du titre.
		{
			selector: 'node',
			style: {
				'label': 'data(title)',
				'shape': 'round-rectangle',
				'width': (node) => labelWidth(node, LEAF_FONT) + 16,
				'height': 26,
				'background-color': '#e2e8f0',
				'border-width': 1,
				'border-color': '#94a3b8',
				'font-size': LEAF_FONT.size,
				'color': '#1f2328',
				'text-valign': 'center',
				'text-halign': 'center',
				'text-wrap': 'ellipsis',
				'text-max-width': LABEL_MAX_WIDTH,
				'min-zoomed-font-size': 6,
			},
		},
		{
			selector: 'node.explored',
			style: {
				'width': (node) => labelWidth(node, EXPLORED_FONT) + 28,
				'height': 36,
				'background-color': '#2563eb',
				'border-color': '#1d4ed8',
				'color': '#fff',
				'font-size': EXPLORED_FONT.size,
				'font-weight': EXPLORED_FONT.weight,
			},
		},
		{ selector: 'node.start', style: { 'border-width': 4, 'border-color': '#f59e0b' } },
		{
			selector: 'node.disambiguation',
			style: { 'background-color': '#fff', 'border-width': 2, 'border-style': 'dashed', 'border-color': '#94a3b8' },
		},
		// Communautés : la couleur de la communauté remplace celle du type de nœud.
		{
			selector: 'node[communityColor]',
			style: { 'background-color': 'data(communityColor)', 'border-color': 'data(communityColor)', 'color': '#fff' },
		},
		{
			selector: 'edge',
			style: {
				'width': 1,
				'opacity': 0.55,
				'line-color': '#94a3b8',
				'target-arrow-color': '#94a3b8',
				'target-arrow-shape': 'triangle',
				'arrow-scale': 0.7,
				'curve-style': 'bezier',
			},
		},
		// Liens des explorations suivantes : plus discrets que ceux de l'article de départ.
		{ selector: 'edge.secondary', style: { 'width': 0.6, 'opacity': 0.35, 'arrow-scale': 0.5 } },
		// Lien vers un article déjà affiché : il relie deux groupes. Une exploration peut en créer des dizaines d'un
		// coup (articles cités par les deux) : ils restent fins, seule leur couleur plus foncée les distingue.
		{
			selector: 'edge.cross',
			style: { 'width': 0.8, 'opacity': 0.45, 'line-color': '#475569', 'target-arrow-color': '#475569' },
		},
		{ selector: '.faded', style: { 'opacity': 0.12 } },
		{
			selector: 'node.path',
			style: {
				'border-width': 5, 'border-color': PATH_COLOR, 'z-index': 10,
				'underlay-color': PATH_COLOR, 'underlay-opacity': 0.25, 'underlay-padding': 8,
			},
		},
		{
			selector: 'edge.path',
			style: {
				'width': 6, 'opacity': 1, 'line-color': PATH_COLOR, 'target-arrow-color': PATH_COLOR, 'z-index': 10,
				'underlay-color': PATH_COLOR, 'underlay-opacity': 0.25, 'underlay-padding': 6,
			},
		},
		// Liens en cours de chargement : un halo bleu qui pulse (la classe loading-dim alterne toutes les 500 ms).
		{
			selector: 'node.loading',
			style: {
				'underlay-color': '#2563eb', 'underlay-padding': 12, 'underlay-opacity': 0.45,
				'underlay-shape': 'round-rectangle',
				'transition-property': 'underlay-opacity', 'transition-duration': 0.45,
			},
		},
		{ selector: 'node.loading.loading-dim', style: { 'underlay-opacity': 0.1 } },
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

// Messages affichés selon le code d'erreur de l'API (ErrorCode côté back). Le back garde des messages neutres ;
// le ton de l'interface se décide ici. Les autres codes (INVALID_REQUEST…) gardent le message du back.
const ERROR_MESSAGES = {
	WIKIPEDIA_UNAVAILABLE: 'Wikipédia fait la sieste. Réessaie dans un instant.',
	ARTICLE_NOT_FOUND: 'Cet article n\'existe pas (ou plus) sur Wikipédia.',
	DISAMBIGUATION_PAGE: 'Ce mot a plusieurs sens. Précise ta recherche, par exemple « Mercure (planète) ».',
	NETWORK_ERROR: 'Impossible de joindre Atlas. Vérifie ta connexion.',
	TOO_MANY_REQUESTS: 'Doucement, trop de clics d\'un coup. Réessaie dans une minute.',
	INTERNAL_ERROR: 'Quelque chose s\'est mal passé de notre côté. Réessaie.',
};

function showError(error) {
	showStatus(ERROR_MESSAGES[error.code] ?? error.message ?? ERROR_MESSAGES.INTERNAL_ERROR, true);
}

/** Nombre écrit à la française : 2 108 et non 2108. */
function formatCount(count) {
	return count.toLocaleString('fr-FR');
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

// Incrémenté à chaque nouveau graphe (recherche, idée, retour à l'accueil) : une réponse qui arrive pour un graphe
// remplacé entre-temps est ignorée, au lieu de s'ajouter au nouveau.
let graphVersion = 0;

// Nombre de liens affichés à chaque exploration ; les autres restent disponibles via « Afficher plus ».
const LINKS_PER_STEP = 50;
// Pour chaque article exploré, ses liens pas encore affichés.
const hiddenLinks = new Map();
// Pour chaque article exploré, les lots de liens ajoutés par « Voir plus », du plus ancien au plus récent :
// « Voir moins » retire le dernier. Le premier lot, celui de l'exploration, n'y est pas : il reste affiché.
const shownBatches = new Map();

/**
 * Choisit les liens à afficher : tous ceux vers des articles déjà dans le graphe (ils relient les articles entre
 * eux, c'est ce qui forme un vrai graphe et pas une étoile), puis au plus {@link LINKS_PER_STEP} nouveaux. Les pages
 * d'homonymie sont écartées. Les nouveaux liens non retenus sont gardés dans {@link hiddenLinks}.
 */
function pickLinks(article, links) {
	const usable = links.filter((link) => link.pageId !== article.pageId && !link.disambiguation);
	const shown = usable.filter((link) => cy.getElementById(nodeId(link.pageId)).nonempty());
	const others = usable.filter((link) => cy.getElementById(nodeId(link.pageId)).empty());
	hiddenLinks.set(article.pageId, others.slice(LINKS_PER_STEP));
	return [...shown, ...others.slice(0, LINKS_PER_STEP)];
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

/**
 * Ajoute un article exploré et une partie de ses liens (voir {@link pickLinks}) ; pas de doublon de nœud ni d'arc.
 *
 * @return le nombre de liens affichés
 */
function addLinks({ article, links }) {
	const firstLayout = cy.nodes().empty();
	const picked = pickLinks(article, links);
	let added = cy.collection();
	cy.batch(() => {
		const source = addNode(article.pageId, article.title, false).addClass('explored');
		for (const link of picked) {
			const existed = cy.getElementById(nodeId(link.pageId)).nonempty();
			const node = addNode(link.pageId, link.title, link.disambiguation);
			const edge = addEdge(article.pageId, link.pageId);
			if (!firstLayout) {
				edge.addClass('secondary');
			}
			if (existed) {
				edge.addClass('cross');
			} else {
				added = added.union(node);
			}
		}
		if (!firstLayout) {
			placeAround(source, added);
		}
	});
	if (firstLayout) {
		cy.layout(layoutOptions(true)).run();
		fitGraph();
	} else if (added.nonempty()) {
		layoutNewNodes(added);
	}
	updateGraphInfo();
	return picked.length;
}

function addEdge(source, target) {
	const id = edgeId(source, target);
	if (cy.getElementById(id).empty()) {
		cy.add({ group: 'edges', data: { id, source: nodeId(source), target: nodeId(target) } });
	}
	return cy.getElementById(id);
}

// Rayon du cercle de liens autour d'un article exploré.
const CLUSTER_RADIUS = 300;

/**
 * Placement par forces (fcose) : les articles liés se rapprochent et les groupes apparaissent. Les écarts sont
 * larges, titres compris, pour que chaque nœud reste lisible quand on zoome.
 */
function layoutOptions(randomize) {
	return {
		name: 'fcose',
		quality: 'default',
		randomize,
		animate: false,
		fit: false,
		nodeDimensionsIncludeLabels: true,
		nodeRepulsion: 20000,
		idealEdgeLength: 160,
		nodeSeparation: 120,
	};
}

/** Place les nœuds {@code added} sans bouger les autres : le reste du graphe garde sa forme. */
function layoutNewNodes(added) {
	const fixed = cy.nodes().difference(added);
	cy.layout({
		...layoutOptions(false),
		fixedNodeConstraint: fixed.map((node) => ({ nodeId: node.id(), position: { ...node.position() } })),
	}).run();
}

/** Point de départ des nouveaux liens : trois cercles décalés autour de l'article, que fcose affine ensuite. */
function placeAround(source, nodes) {
	const center = source.position();
	nodes.forEach((node, index) => {
		const angle = (2 * Math.PI * index) / nodes.length;
		const radius = CLUSTER_RADIUS * (1 + 0.3 * (index % 3));
		node.position({ x: center.x + radius * Math.cos(angle), y: center.y + radius * Math.sin(angle) });
	});
}

/**
 * Avant d'afficher ses liens, écarte l'article vers l'extérieur du graphe, du côté opposé au centre : ses liens
 * auront de la place autour de lui, sans se mêler aux autres groupes.
 *
 * @return une promesse résolue à la fin du déplacement
 */
function isolate(node) {
	const others = cy.nodes().difference(node);
	if (others.empty()) {
		return Promise.resolve();
	}
	const box = others.boundingBox();
	const center = { x: (box.x1 + box.x2) / 2, y: (box.y1 + box.y2) / 2 };
	const position = node.position();
	let dx = position.x - center.x;
	let dy = position.y - center.y;
	const length = Math.hypot(dx, dy);
	if (length < 1) {
		dx = 1;
		dy = 0;
	} else {
		dx /= length;
		dy /= length;
	}
	const distance = Math.max(box.w, box.h) / 2 + CLUSTER_RADIUS * 2;
	const target = { x: center.x + dx * distance, y: center.y + dy * distance };
	return node.animation({ position: target, duration: 400, easing: 'ease-out-cubic' }).play().promise();
}

/** Cadre la vue sur un article et ses liens. */
function focusOnCluster(pageId) {
	const cluster = cy.getElementById(nodeId(pageId)).closedNeighborhood();
	cy.animate({ fit: { eles: cluster, padding: 60 } }, { duration: 400 });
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
	$('communities-button').disabled = empty;
	$('legend-button').disabled = empty;
	if (empty) {
		$('legend').hidden = true;
		$('legend-button').setAttribute('aria-pressed', 'false');
	}
	const explored = cy.nodes('.explored').length;
	$('graph-stats').textContent = empty
		? ''
		: `${formatCount(explored)} ouvert${explored > 1 ? 's' : ''} · ${formatCount(cy.nodes().length)} articles`;
}

$('legend-button').addEventListener('click', () => {
	const shown = $('legend').hidden;
	$('legend').hidden = !shown;
	$('legend-button').setAttribute('aria-pressed', String(shown));
});

// ---------- Accueil ----------

/**
 * Passe de l'accueil (recherche au centre) au graphe (recherche en haut), ou l'inverse. Le graphe garde son état :
 * revenir à l'accueil ne l'efface pas.
 */
function showHome(home) {
	document.body.classList.toggle('home', home);
	if (!home) {
		// le conteneur du graphe vient de recevoir sa taille : Cytoscape doit la relire
		requestAnimationFrame(() => cy.resize());
	}
}

/** Ouvre l'article qui porte exactement ce titre (idées proposées sur l'accueil). */
async function openTitle(title) {
	const version = ++graphVersion;
	$('search-input').value = title;
	showHome(false);
	showGraphLoading(`On prépare la carte de « ${title} »…`);
	try {
		const { results } = await api.find(title);
		if (version !== graphVersion) {
			return; // une autre recherche a été lancée entre-temps
		}
		if (results.length === 0) {
			cancelGraphLoading();
			showStatus(`Pas trouvé « ${title} » sur Wikipédia.`, true);
			return;
		}
		startFrom(results[0].pageId);
	} catch (error) {
		if (version === graphVersion) {
			cancelGraphLoading();
			showError(error);
		}
	}
}

/** Abandonne le chargement en cours ; sans graphe à montrer, on revient à l'accueil. */
function cancelGraphLoading() {
	hideGraphLoading();
	if (cy.nodes().empty()) {
		showHome(true);
	}
}

// Revenir à l'accueil abandonne les chargements en cours : leurs réponses seront ignorées. L'ancien graphe peut
// réapparaître (recherche sans résultat) : ses articles ne doivent pas rester marqués « en chargement ».
$('home-link').addEventListener('click', () => {
	graphVersion++;
	loadingPageIds.clear();
	refreshPanelButtons();
	hideGraphLoading();
	showHome(true);
	$('search-input').focus();
});
for (const idea of document.querySelectorAll('.idea')) {
	idea.addEventListener('click', () => openTitle(idea.dataset.title));
}

/** Nouvelle recherche : le graphe est remplacé, ainsi que le chemin et les communautés affichés. */
async function startFrom(pageId) {
	const version = ++graphVersion;
	showHome(false);
	// Le titre choisi est déjà dans la barre de recherche quand on arrive ici.
	showGraphLoading(`On prépare la carte de « ${$('search-input').value} »…`);
	try {
		const response = await api.links(pageId);
		if (version !== graphVersion) {
			return; // une recherche plus récente, ou un retour à l'accueil, a pris le relais
		}
		clearRoute();
		hideCommunities();
		cy.elements().remove();
		hiddenLinks.clear();
		shownBatches.clear();
		loadingPageIds.clear();
		addLinks(response);
		cy.getElementById(nodeId(response.article.pageId)).addClass('start');
		selectNode(response.article.pageId);
		hideGraphLoading();
	} catch (error) {
		if (version === graphVersion) {
			cancelGraphLoading();
			showError(error);
		}
	}
}

/** Chargement d'une nouvelle recherche : un indicateur au centre du graphe, qui masque l'ancien graphe. */
function showGraphLoading(message) {
	$('graph-loading-text').textContent = message;
	$('graph-loading').hidden = false;
	$('empty-state').hidden = true;
}

function hideGraphLoading() {
	$('graph-loading').hidden = true;
	updateGraphInfo();
}

/**
 * Fait pulser un halo autour du nœud tant que ses liens se chargent.
 *
 * @return la fonction qui arrête le pulsé
 */
function startPulse(node) {
	node.addClass('loading');
	const timer = setInterval(() => node.toggleClass('loading-dim'), 500);
	return () => {
		clearInterval(timer);
		node.removeClass('loading loading-dim');
	};
}

// Articles dont les liens sont en cours de chargement : un double clic ne relance pas la requête.
const loadingPageIds = new Set();

/** Exploration d'un nœud : ses liens s'ajoutent au graphe existant. */
async function explore(pageId) {
	if (loadingPageIds.has(pageId)) {
		return;
	}
	const version = graphVersion;
	loadingPageIds.add(pageId);
	refreshPanelButtons();
	const node = cy.getElementById(nodeId(pageId));
	showLoading(`On récupère les liens de « ${node.data('title')} »…`);
	const stopPulse = startPulse(node);
	try {
		// Le déplacement et la requête se font en même temps : l'article est isolé quand ses liens arrivent.
		const [response] = await Promise.all([api.links(pageId), isolate(node)]);
		if (version !== graphVersion) {
			return; // le graphe a été remplacé : ces liens appartiennent à l'ancien
		}
		const shown = addLinks(response);
		showStatus(linksAddedMessage(pageId, shown));
		selectNode(pageId);
		focusOnCluster(pageId);
		refreshAnalyses();
	} catch (error) {
		if (version === graphVersion) {
			showError(error);
		}
	} finally {
		stopPulse();
		if (version === graphVersion) {
			loadingPageIds.delete(pageId);
			refreshPanelButtons();
		}
	}
}

/** Affiche les {@link LINKS_PER_STEP} liens suivants d'un article déjà exploré. */
function showMoreLinks(pageId) {
	const remaining = hiddenLinks.get(pageId) ?? [];
	const shown = addLinks({ article: { pageId, title: titleOf(pageId) }, links: remaining });
	// Le lot affiché : les liens sortis de la réserve.
	const stillHidden = new Set(hiddenLinks.get(pageId).map((link) => link.pageId));
	const batch = remaining.filter((link) => !stillHidden.has(link.pageId));
	shownBatches.set(pageId, [...(shownBatches.get(pageId) ?? []), batch]);
	showStatus(linksAddedMessage(pageId, shown));
	focusOnCluster(pageId);
	refreshPanelButtons();
	refreshAnalyses();
}

// Articles dont « Voir moins » garde le lien : ils ont pris un rôle depuis leur affichage (exploré, départ, chemin).
const KEPT_NODES = '.explored, .start, .path, .route-from, .route-to';

/**
 * Retire le dernier lot de liens affiché par « Voir plus » pour cet article ; les liens retirés retournent en tête
 * de la réserve, et un « Voir plus » les réaffiche. Le lien vers un article qui a pris un rôle ({@link KEPT_NODES},
 * exploration en cours) reste affiché. Un nœud n'est retiré que s'il n'est plus relié à rien.
 */
function showFewerLinks(pageId) {
	const batch = shownBatches.get(pageId)?.pop();
	if (batch === undefined) {
		return;
	}
	const removed = batch.filter((link) => {
		const node = cy.getElementById(nodeId(link.pageId));
		return !node.is(KEPT_NODES) && !loadingPageIds.has(link.pageId);
	});
	cy.batch(() => {
		for (const link of removed) {
			cy.getElementById(edgeId(pageId, link.pageId)).remove();
			const node = cy.getElementById(nodeId(link.pageId));
			if (node.connectedEdges().empty()) {
				node.remove();
			}
		}
	});
	hiddenLinks.set(pageId, [...removed, ...(hiddenLinks.get(pageId) ?? [])]);
	updateGraphInfo();
	showStatus(removed.length > 1 ? `${formatCount(removed.length)} liens retirés.` : `${removed.length} lien retiré.`);
	focusOnCluster(pageId);
	refreshPanelButtons();
	refreshAnalyses();
}

/** « 50 liens ajoutés. Il en reste 448 sous le coude. » */
function linksAddedMessage(pageId, shown) {
	const remaining = hiddenLinks.get(pageId)?.length ?? 0;
	const added = shown > 1 ? `${formatCount(shown)} liens ajoutés.` : `${shown} lien ajouté.`;
	return remaining > 0 ? `${added} Il en reste ${formatCount(remaining)} sous le coude.` : added;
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
	$('panel-description').textContent = 'On charge le résumé…';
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
		$('panel-extract').textContent = summary.extract ?? 'Pas de résumé pour cet article.';
		$('panel-warning').hidden = !summary.disambiguation;
		if (isWikimediaUrl(summary.thumbnailUrl)) {
			$('panel-image').src = summary.thumbnailUrl;
			$('panel-image').alt = `Illustration de l'article « ${summary.title} »`;
			$('panel-image').hidden = false;
		}
		if (isWikimediaUrl(summary.wikipediaUrl)) {
			$('wikipedia-link').href = summary.wikipediaUrl;
			$('wikipedia-link').hidden = false;
		}
	} catch (error) {
		$('panel-description').textContent = '';
		showError(error);
	}
}

/**
 * Vrai pour un lien https vers Wikipédia ou Wikimedia. Le back filtre déjà ces liens ; on revérifie avant de les
 * mettre dans un href ou un src, pour ne jamais dépendre d'une seule barrière.
 */
function isWikimediaUrl(value) {
	if (!value) {
		return false;
	}
	try {
		const url = new URL(value);
		const host = url.hostname.toLowerCase();
		return url.protocol === 'https:' && url.username === ''
			&& ['wikipedia.org', 'wikimedia.org'].some((domain) => host === domain || host.endsWith(`.${domain}`));
	} catch {
		return false;
	}
}

// Une image qui ne charge pas est masquée plutôt que remplacée par l'icône d'image cassée.
$('panel-image').addEventListener('error', () => {
	$('panel-image').hidden = true;
});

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
	exploreButton.textContent = loading ? 'On les récupère…' : explored ? 'Liens affichés' : 'Voir ses liens';

	const remaining = hiddenLinks.get(panelPageId)?.length ?? 0;
	const moreButton = $('more-button');
	moreButton.hidden = remaining === 0;
	moreButton.textContent = `Voir ${Math.min(remaining, LINKS_PER_STEP)} liens de plus (${formatCount(remaining)} en réserve)`;

	const lastBatch = shownBatches.get(panelPageId)?.at(-1);
	const lessButton = $('less-button');
	lessButton.hidden = lastBatch === undefined;
	lessButton.textContent = lastBatch?.length === 1
		? 'Retirer le dernier lien'
		: `Retirer les ${formatCount(lastBatch?.length ?? 0)} derniers liens`;

	// Un chemin part d'un article exploré : on ne connaît pas les liens des autres.
	const fromButton = $('route-from-button');
	fromButton.disabled = !explored;
	fromButton.title = explored ? '' : 'Ouvre d\'abord ses liens pour en partir.';
}

$('explore-button').addEventListener('click', () => explore(panelPageId));
$('more-button').addEventListener('click', () => showMoreLinks(panelPageId));
$('less-button').addEventListener('click', () => showFewerLinks(panelPageId));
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
		$('route-result').textContent = route.from === null ? 'Choisis un départ.' : 'Choisis une arrivée.';
	}
}

async function showPath() {
	const version = ++routeVersion;
	cy.elements('.path').removeClass('path');
	$('route-result').textContent = 'On cherche le chemin…';
	try {
		const result = await api.path(route.from, route.to, exploredPageIds());
		if (version !== routeVersion) {
			return; // le départ, l'arrivée ou le graphe ont changé entre-temps
		}
		if (!result.found) {
			$('route-result').textContent = 'Pas de chemin avec ce que tu as ouvert. Ouvre un peu plus, il existe peut-être.';
			return;
		}
		highlightPath(result.path);
		const clicks = result.length <= 1 ? `${result.length} clic` : `${result.length} clics`;
		$('route-result').textContent = `${clicks} : ${result.path.map((step) => step.title).join(' → ')}`;
	} catch (error) {
		if (version === routeVersion) {
			$('route-result').textContent = '';
			showError(error);
		}
	}
}

/**
 * Surligne les étapes du chemin. Le back calcule sur tous les liens en cache, pas seulement ceux affichés : une
 * étape ou un lien encore masqué est d'abord ajouté au graphe.
 */
function highlightPath(steps) {
	let added = cy.collection();
	cy.batch(() => {
		steps.forEach((step, index) => {
			const existed = cy.getElementById(nodeId(step.pageId)).nonempty();
			const node = addNode(step.pageId, step.title, false).addClass('path');
			if (index === 0) {
				return;
			}
			const previous = cy.getElementById(nodeId(steps[index - 1].pageId));
			if (!existed) {
				// point de départ près de l'étape précédente ; fcose l'affine ensuite
				const position = previous.position();
				node.position({ x: position.x + CLUSTER_RADIUS / 2, y: position.y });
				added = added.union(node);
			}
			addEdge(steps[index - 1].pageId, step.pageId).addClass('path');
		});
	});
	if (added.nonempty()) {
		layoutNewNodes(added);
		updateGraphInfo();
	}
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
		showLoading('On regroupe les articles qui vont ensemble…');
	}
	try {
		const result = await api.communities(exploredPageIds());
		if (version !== communitiesVersion) {
			return;
		}
		const communities = result.communities
			.map((community) => ({
				...community,
				// seuls les articles affichés : les liens masqués font partie du calcul, pas du graphe
				nodes: cy.collection(community.pageIds
					.map((pageId) => cy.getElementById(nodeId(pageId)))
					.filter((node) => node.nonempty())),
			}))
			// une communauté faite uniquement d'articles masqués n'a rien à montrer
			.filter((community) => community.nodes.nonempty())
			// classées et comptées sur ce qui est affiché, comme le reste de la liste
			.sort((a, b) => b.nodes.length - a.nodes.length)
			.map((community, index) => ({ ...community, color: communityColor(index) }));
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
		const shown = community.nodes.length;
		size.textContent = shown > 1 ? `${formatCount(shown)} articles` : '1 article';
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
	suggestions.replaceChildren();
	suggestions.removeAttribute('aria-busy');
	input.setAttribute('aria-expanded', 'false');
	input.removeAttribute('aria-activedescendant');
}

/** « On cherche… » dans la liste, le temps que les suggestions arrivent. */
function showSearchLoading() {
	const loading = document.createElement('li');
	loading.className = 'loading';
	loading.textContent = 'On cherche…';
	suggestions.replaceChildren(loading);
	suggestions.setAttribute('aria-busy', 'true');
	suggestions.hidden = false;
}

input.addEventListener('input', () => {
	hideSuggestions();
	const query = input.value.trim();
	if (query.length < 2) {
		return;
	}
	const version = searchVersion;
	searchTimer = setTimeout(() => search(query, version), 600);
	showSearchLoading();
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
			hideSuggestions();
			showError(error);
		}
	}
}

function renderSuggestions(results) {
	suggestions.replaceChildren();
	suggestions.removeAttribute('aria-busy');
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
		// une page d'homonymie ne s'ouvre pas : on prévient avant le clic
		description.textContent = result.description
			?? (result.disambiguation ? 'Plusieurs sens : précise ta recherche' : '');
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
