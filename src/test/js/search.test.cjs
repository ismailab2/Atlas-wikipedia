const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { resolve } = require('node:path');
const { test } = require('node:test');
const vm = require('node:vm');

const source = readFileSync(resolve(__dirname, '../../main/resources/static/app.js'), 'utf8');
const start = source.indexOf("const input = $('search-input');");
const end = source.indexOf('updateGraphInfo();', start);
assert.ok(start >= 0 && end > start, 'La section recherche doit être présente.');

// Le graphe et le réseau sont remplacés pour tester les vrais gestionnaires de recherche sans navigateur.
function element() {
    const classes = new Set();
    const handlers = {};
    return {
        value: '', hidden: false, children: [], attributes: {},
        classList: {
            contains: name => classes.has(name),
            remove: name => classes.delete(name),
            toggle(name, enabled) { enabled ? classes.add(name) : classes.delete(name); },
        },
        setAttribute(name, value) { this.attributes[name] = value; },
        removeAttribute(name) { delete this.attributes[name]; },
        append(...items) { this.children.push(...items); },
        replaceChildren() { this.children = []; },
        querySelectorAll() { return this.children.filter(item => item.attributes.role === 'option'); },
        addEventListener(name, handler) { handlers[name] = handler; },
        emit(name, event = {}) { handlers[name](event); },
        click() { this.emit('click'); },
        scrollIntoView(options) { this.scrollOptions = options; },
    };
}

function setup() {
    const input = element();
    const suggestions = element();
    suggestions.hidden = true;
    const document = element();
    document.createElement = element;
    const timers = new Map();
    const requests = [];
    const opened = [];
    const errors = [];
    let nextTimer = 0;
    const context = vm.createContext({
        $: id => id === 'search-input' ? input : suggestions,
        document,
        setTimeout(callback, delay) {
            const id = ++nextTimer;
            timers.set(id, { callback, delay });
            return id;
        },
        clearTimeout(id) { timers.delete(id); },
        api: { search(query) {
            return new Promise((resolve, reject) => requests.push({ query, resolve, reject }));
        } },
        startFrom(pageId) { opened.push(pageId); },
        showError(error) { errors.push(error); },
    });
    vm.runInContext(source.slice(start, end), context);
    return {
        input, suggestions, document, timers, requests, opened, errors,
        type(value) { input.value = value; input.emit('input'); },
        fireSearch() {
            assert.equal(timers.size, 1);
            const [id, timer] = [...timers][0];
            assert.equal(timer.delay, 600);
            timers.delete(id);
            return timer.callback();
        },
        press(key, isComposing = false) {
            let prevented = false;
            input.emit('keydown', { key, isComposing, preventDefault() { prevented = true; } });
            return prevented;
        },
        async show(results = [{ pageId: 10, title: 'Mot' }, { pageId: 20, title: 'Moteur' }]) {
            this.type('mot');
            const request = this.fireSearch();
            requests.at(-1).resolve({ results });
            await request;
        },
    };
}

function selected(app, index) {
    const items = app.suggestions.querySelectorAll();
    assert.equal(app.input.attributes['aria-activedescendant'], items[index].id);
    assert.equal(items.filter(item => item.classList.contains('active')).length, 1);
    items.forEach((item, position) => assert.equal(item.attributes['aria-selected'], String(position === index)));
    assert.equal(items[index].scrollOptions.block, 'nearest');
}

test('la saisie rapide attend 600 ms et ne recherche que le dernier texte', async () => {
    const app = setup(); app.type('mo'); app.type('mot');
    assert.equal(app.requests.length, 0);
    const pending = app.fireSearch();
    assert.equal(app.requests[0].query, 'mot');
    app.requests[0].resolve({ results: [] }); await pending;
});

test('le champ vide ou trop court annule la recherche', () => {
    for (const value of ['', ' ', 'm']) {
        const app = setup(); app.type('mot'); app.type(value);
        assert.equal(app.timers.size, 0);
        assert.equal(app.requests.length, 0);
        assert.equal(app.suggestions.hidden, true);
    }
});

test('les flèches bouclent et Entrée ouvre le bon pageId', async () => {
    const app = setup(); await app.show();
    assert.equal(app.input.attributes['aria-expanded'], 'true');
    assert.equal(app.press('ArrowDown'), true); selected(app, 0);
    app.press('ArrowDown'); selected(app, 1);
    app.press('ArrowDown'); selected(app, 0);
    app.press('ArrowUp'); selected(app, 1);
    app.press('Enter');
    assert.deepEqual(app.opened, [20]);
    assert.equal(app.input.value, 'Moteur');
    assert.equal(app.suggestions.hidden, true);
    assert.equal(app.input.attributes['aria-expanded'], 'false');
    assert.equal(app.input.attributes['aria-activedescendant'], undefined);
});

test('un clic et Entrée sans sélection ouvrent la suggestion attendue', async () => {
    const app = setup(); await app.show();
    app.suggestions.children[1].click();
    assert.deepEqual(app.opened, [20]);
    await app.show(); app.press('Enter');
    assert.deepEqual(app.opened, [20, 10]);
});

test('haut sélectionne le dernier résultat ; un résultat unique reste sélectionné', async () => {
    const app = setup(); await app.show(); app.press('ArrowUp'); selected(app, 1);
    await app.show([{ pageId: 30, title: 'Unique' }]);
    app.press('ArrowUp'); selected(app, 0);
    app.press('ArrowDown'); selected(app, 0);
});

test('aucun résultat affiche un message sans option sélectionnable', async () => {
    const app = setup(); await app.show([]);
    assert.equal(app.suggestions.children[0].textContent, 'Aucun article trouvé.');
    for (const key of ['ArrowDown', 'ArrowUp', 'Enter']) assert.equal(app.press(key), false);
    assert.deepEqual(app.opened, []);
});

test('Échap, Tab et le clic extérieur ferment la liste', async () => {
    const app = setup();
    for (const key of ['Escape', 'Tab']) {
        await app.show(); app.press('ArrowDown'); app.press(key);
        assert.equal(app.suggestions.hidden, true);
        assert.equal(app.input.attributes['aria-activedescendant'], undefined);
        app.press('Enter'); assert.deepEqual(app.opened, []);
    }
    await app.show(); app.document.emit('click', { target: { closest: () => null } });
    assert.equal(app.suggestions.hidden, true);
});

test('la composition de caractères ne déplace pas la sélection', async () => {
    const app = setup(); await app.show();
    assert.equal(app.press('ArrowDown', true), false);
    assert.equal(app.input.attributes['aria-activedescendant'], undefined);
});

test('une réponse après effacement ou Échap ne rouvre pas la liste', async () => {
    for (const close of [app => app.type(''), app => app.press('Escape')]) {
        const app = setup(); app.type('mot'); const pending = app.fireSearch();
        close(app); app.requests[0].resolve({ results: [{ pageId: 10, title: 'Mot' }] }); await pending;
        assert.equal(app.suggestions.hidden, true);
        assert.equal(app.suggestions.children.length, 0);
    }
});

test('les réponses désordonnées ne remplacent pas les résultats les plus récents', async () => {
    const app = setup(); app.type('mot'); const first = app.fireSearch();
    app.type('par'); const second = app.fireSearch();
    app.requests[1].resolve({ results: [{ pageId: 40, title: 'Paris' }] }); await second;
    app.requests[0].resolve({ results: [{ pageId: 10, title: 'Mot' }] }); await first;
    assert.equal(app.suggestions.children[0].attributes['aria-label'], 'Paris');
});

test('une erreur périmée est ignorée ; une erreur courante reste visible', async () => {
    const app = setup(); app.type('mot'); const first = app.fireSearch();
    app.type('par'); app.requests[0].reject(new Error('ancienne erreur')); await first;
    assert.deepEqual(app.errors, []);
    const second = app.fireSearch(); const error = new Error('erreur courante');
    app.requests[1].reject(error); await second;
    assert.deepEqual(app.errors, [error]);
});
