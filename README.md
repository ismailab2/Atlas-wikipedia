# Atlas Wikipédia

Explorer Wikipédia comme un graphe : chaque article est un nœud, chaque lien un arc.
L'application cherche un article, affiche les articles vers lesquels il pointe, permet d'explorer
un nœud pour agrandir le graphe, et calcule des plus courts chemins et des communautés.

## Fonctionnalités

- **Recherche** avec suggestions pendant la saisie ; les redirections sont suivies (« USA » donne « États-Unis »).
- **Graphe** d'un article : 50 articles cités par exploration, les autres à la demande (« Voir 50 liens de plus »).
- **Exploration** : un double clic sur un article ajoute ses liens au graphe.
- **Panneau de détails** : résumé, image et lien vers Wikipédia.
- **Plus court chemin** entre deux articles explorés, surligné dans le graphe.
- **Communautés** (Label Propagation) : les articles qui vont ensemble prennent la même couleur.
- **Cache PostgreSQL** devant Wikipédia : un article déjà vu s'affiche sans appel à Wikipédia, et reste disponible
  si Wikipédia ne répond pas.

## Prérequis

- Java 25
- Docker (base PostgreSQL et tests)

## Lancer

```bash
cp .env.example .env   # puis choisir un vrai mot de passe
docker compose up --build
```

`--build` est indispensable : sans lui, Docker relance l'image construite la dernière fois, avec l'ancien code.

L'application répond sur http://localhost:8080 et le contrat d'API sur http://localhost:8080/swagger-ui.html.

### Démo sur un réseau local

L'application est accessible depuis les autres appareils du même Wi-Fi, à l'adresse `http://<adresse du PC>:8080`
(`hostname -I` donne l'adresse, la première de la liste). La base, elle, n'est jamais ouverte au réseau.
Les Wi-Fi d'établissement isolent souvent les appareils entre eux : le partage de connexion d'un téléphone
contourne ce blocage.

### Configuration

| Variable | Par défaut | Rôle |
| -------- | ---------- | ---- |
| `ATLAS_API_DOCS` | `true` | Swagger UI et `/v3/api-docs` ; `false` sur un serveur public |
| `ATLAS_RATE_LIMIT_REQUESTS` | `120` | requêtes `/api/**` par minute et par adresse IP |
| `ATLAS_RATE_LIMIT_LINKS` | `30` | requêtes de liens par minute et par adresse IP (elles déclenchent des appels à Wikipédia) |
| `ATLAS_RATE_LIMIT_ENABLED` | `true` | coupe la limite, pour des tests de charge uniquement |
| `WIKIPEDIA_USER_AGENT` | contact de l'équipe | identifiant envoyé à Wikipédia ; il doit contenir un moyen de contact |

## Sécurité

- Le serveur ne fait pas confiance au front : identifiants et tailles de listes validés (au plus 500 articles
  explorés par requête), limite de requêtes par adresse IP (réponse 429).
- En-têtes de sécurité sur toutes les réponses : Content-Security-Policy stricte, `nosniff`, interdiction d'afficher
  le site dans une iframe, pas de `Referer` envoyé.
- Les liens et images renvoyés au navigateur ne pointent que vers `https://*.wikipedia.org` ou `*.wikimedia.org`.
- Tout le texte venant de Wikipédia est affiché comme du texte (`textContent`), jamais interprété comme du HTML.

Pour développer depuis l'IDE, ne lancer que la base (`docker compose up db`) puis l'application :

```bash
./mvnw spring-boot:run
```

Hors Docker, l'application se connecte avec l'utilisateur `atlas` et le mot de passe `atlas`. Si le mot de passe
choisi dans `.env` est différent, le passer à l'application avec la variable `DB_PASSWORD`.

## Rechercher un article

Saisir au moins deux caractères dans la barre de recherche. Après une pause de 600 ms,
jusqu'à dix suggestions de Wikipédia en français apparaissent sous le champ.
Les espaces au début et à la fin sont ignorés.

| Action | Résultat |
| ------ | -------- |
| Flèche bas / haut, avec le curseur dans le champ | Sélectionner la suggestion suivante / précédente ; la liste boucle à ses extrémités. |
| Entrée | Choisir la suggestion sélectionnée, ou la première si aucune n'est sélectionnée. |
| Clic sur une suggestion | Choisir cet article. |
| Échap, Tab ou clic hors de la recherche | Fermer les suggestions. Tab conserve son déplacement habituel du focus. |
| Effacer la saisie | Fermer la liste sans lancer de recherche. |

Sans résultat, la liste affiche « Aucun article trouvé. ». Une réponse à une ancienne saisie
est ignorée pour ne pas remplacer les suggestions de la saisie actuelle.
Les flèches servent à parcourir cette liste, pas à changer d'article dans le graphe.

La sélection transmet le `pageId` de l'article au chargement du graphe.

## API de suggestions

`GET /api/search/suggestions?q=mot&limit=5` recherche des titres à partir d'une saisie partielle.
L'endpoint `GET /api/search` reste consacré à la recherche par titre exact.

| Paramètre | Règle |
| --------- | ----- |
| `q` | Obligatoire. Espaces de début et de fin retirés ; au moins deux caractères si non vide. |
| `limit` | Entier de 1 à 50, égal à 10 par défaut. |

```bash
curl "http://localhost:8080/api/search/suggestions?q=mot&limit=5"
```

La réponse contient une liste `results`. Chaque suggestion fournit `pageId`, `title`,
`description`, `thumbnailUrl` et `disambiguation` (page d'homonymie).
`description` et `thumbnailUrl` peuvent être `null`.
Les résultats conservent l'ordre de pertinence de Wikipédia ; les pages invalides,
sans titre ou sans identifiant positif sont écartées.

Une saisie vide ou composée uniquement d'espaces renvoie `{"results":[]}` sans appel à Wikipédia.
L'absence de résultats renvoie également cette liste vide.
Une saisie non vide de moins de deux caractères ou une limite invalide renvoie HTTP 400.
Le frontend appelle cet endpoint ; le backend interroge l'API MediaWiki avec `generator=prefixsearch`.

## Tests

```bash
./mvnw test
```

Les tests démarrent leur propre PostgreSQL avec Testcontainers : Docker doit tourner, mais pas Docker Compose.

Les tests JavaScript de la recherche utilisent Node.js 20 ou plus, sans dépendance à installer :

```bash
node --test src/test/js/search.test.cjs
```

Ils vérifient la sélection au clic/clavier, le délai de recherche et les réponses réseau périmées,
avec un DOM et une API simulés. Ils ne remplacent pas la vérification du graphe dans le navigateur.

## Organisation

| Dossier                              | Contenu                                        |
| ------------------------------------ | ---------------------------------------------- |
| `src/main/java/fr/atlas/atlas/`      | Application Spring Boot                        |
| `src/main/resources/db/migration/`   | Migrations Flyway (schéma)                     |
| `src/test/`                          | Tests (JUnit, Testcontainers)                  |
| `team/`                              | Présentation des membres de l'équipe           |
| `docker-ci-hello/`                   | Exercices de prise en main Docker et CI        |

## Workflow Git

- Une branche par story, créée depuis `develop` : `feature/USxx-description`
- Merge Request vers `develop`, relue et fusionnée par un autre membre
- `develop` est fusionnée dans `main` en fin de sprint
