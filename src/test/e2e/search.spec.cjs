const { test, expect } = require('@playwright/test');
const wikipedia = require('./wikipedia.json');
const moteur = require('./moteur.json');

const wiremockURL = process.env.WIREMOCK_URL || 'http://127.0.0.1:18082';

test.beforeEach(async ({ request, page }) => {
    // Seule l'API externe est simulée. Le navigateur appelle le vrai backend Atlas.
    const reset = await request.post(`${wiremockURL}/__admin/reset`);
    expect(reset.ok()).toBeTruthy();
    const imported = await request.post(`${wiremockURL}/__admin/mappings/import`, {
        data: { mappings: [...wikipedia.mappings, ...moteur.mappings] },
    });
    expect(imported.ok()).toBeTruthy();
    await page.goto('/');
});

test('choisir une suggestion au clavier affiche le graphe et le résumé', async ({ page }) => {
    const search = page.getByRole('combobox', { name: 'Chercher un article' });
    await search.fill('Par');
    await expect(page.getByRole('option')).toHaveCount(2);

    await search.press('ArrowDown');
    await expect(page.getByRole('option', { name: 'Paris', exact: true }))
        .toHaveAttribute('aria-selected', 'true');
    await search.press('ArrowDown');
    await expect(page.getByRole('option', { name: 'Parme', exact: true }))
        .toHaveAttribute('aria-selected', 'true');
    await search.press('ArrowUp');
    await expect(page.getByRole('option', { name: 'Paris', exact: true }))
        .toHaveAttribute('aria-selected', 'true');
    await search.press('Enter');

    await expect(search).toHaveValue('Paris');
    await expect(page.getByRole('listbox')).toBeHidden();
    await expect(page.locator('#graph-stats')).toHaveText('3 articles · 2 liens · 1 explorés');
    await expect(page.locator('#empty-state')).toBeHidden();
    await expect(page.getByRole('heading', { name: 'Paris', exact: true })).toBeVisible();
    await expect(page.locator('#panel-extract')).toHaveText('Paris est la capitale de la France.');
    await expect(page.getByRole('link', { name: 'Ouvrir dans Wikipédia' }))
        .toHaveAttribute('href', 'https://fr.wikipedia.org/wiki/Paris');
    await expect(page.getByRole('button', { name: 'Déjà exploré' })).toBeDisabled();
    await expect(page.locator('#loading')).toBeHidden();
});

test('une panne de Wikipédia affiche une erreur sans bloquer la recherche suivante', async ({ page }) => {
    const search = page.getByRole('combobox', { name: 'Chercher un article' });
    await search.fill('Panne');

    await expect(page.getByRole('status')).toHaveText(
        'Le serveur Atlas rencontre un problème. Réessayez plus tard.',
    );
    await expect(page.locator('#loading')).toBeHidden();
    await expect(page.getByRole('listbox')).toBeHidden();

    await search.fill('Par');
    await page.getByRole('option', { name: 'Paris', exact: true }).click();
    await expect(page.locator('#graph-stats')).toHaveText('3 articles · 2 liens · 1 explorés');
    await expect(page.locator('#panel-extract')).toHaveText('Paris est la capitale de la France.');
    await expect(page.locator('#loading')).toBeHidden();
});

test('explorer Moteur puis Combustion enrichit le graphe sans perdre de liens ni créer de doublons', async ({ page }) => {
    await page.getByRole('combobox', { name: 'Chercher un article' }).fill('mot');
    await page.getByRole('option', { name: 'Moteur', exact: true }).click();
    await expect(page.locator('#graph-stats')).toHaveText('13 articles · 12 liens · 1 explorés');
    await expect(page.locator('#panel-extract')).toHaveText('Un moteur transforme une énergie en énergie mécanique.');
    await expect(page.locator('#loading')).toBeHidden();
    await test.info().attach('Graphe avant exploration', {
        body: await page.screenshot(), contentType: 'image/png',
    });

    const graph = page.locator('#graph');
    // Le canvas n'a pas d'élément HTML par nœud : on lit sa position, puis on clique réellement.
    // shortcut: _cyreg est interne à Cytoscape 3.33.1 ; vérifier cet accès lors d'une mise à jour.
    const combustionPosition = await graph.evaluate(async (container) => {
        // Attendre le recadrage du graphe après l'ouverture du panneau de détails.
        await new Promise(requestAnimationFrame);
        return container._cyreg.cy.getElementById('43030').renderedPosition();
    });
    await graph.click({ position: combustionPosition });
    await expect(page.getByRole('heading', { name: 'Combustion', exact: true })).toBeVisible();
    await expect(page.locator('#panel-extract')).toHaveText('La combustion libère de la chaleur par réaction chimique.');
    // Sélectionner un nœud ouvre son résumé, sans encore explorer ses liens.
    await expect(page.locator('#graph-stats')).toHaveText('13 articles · 12 liens · 1 explorés');

    const explore = page.getByRole('button', { name: 'Explorer ce nœud' });
    await expect(explore).toBeEnabled();
    await explore.click();

    await expect(page.locator('#graph-stats')).toHaveText('21 articles · 22 liens · 2 explorés');
    await expect(page.getByRole('heading', { name: 'Combustion', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Déjà exploré' })).toBeDisabled();
    await expect(page.locator('#loading')).toBeHidden();

    // Vérifier aussi quels articles et liens sont conservés, pas seulement leur nombre.
    const contents = await graph.evaluate((container) => {
        const cy = container._cyreg.cy;
        return {
            ids: cy.nodes().map(node => node.id()).sort(),
            links: cy.edges().map(edge => edge.id()).sort(),
        };
    });
    expect(contents.ids).toEqual([
        '43029', '43030', '43031', '43032', '43033', '43034', '43035',
        '43036', '43037', '43038', '43039', '43040', '43041', '43042',
        '43043', '43044', '43045', '43046', '43047', '43048', '43049',
    ]);
    expect(contents.links).toEqual([
        '43029->43030', '43029->43031', '43029->43032', '43029->43033',
        '43029->43034', '43029->43035', '43029->43036', '43029->43037',
        '43029->43038', '43029->43039', '43029->43040', '43029->43041',
        '43030->43029', '43030->43031', '43030->43042', '43030->43043',
        '43030->43044', '43030->43045', '43030->43046', '43030->43047',
        '43030->43048', '43030->43049',
    ]);
    // Les captures montrent le canvas, contrairement à sa simple reconstruction HTML dans la trace.
    await test.info().attach('Graphe après exploration', {
        body: await page.screenshot(), contentType: 'image/png',
    });
});
