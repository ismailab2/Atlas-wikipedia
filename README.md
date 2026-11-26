# Atlas Wikipédia

Explorer Wikipédia comme un graphe : chaque article est un nœud, chaque lien un arc.
L'application cherche un article, affiche les articles vers lesquels il pointe, permet d'explorer
un nœud pour agrandir le graphe, et calcule des plus courts chemins et des communautés.

## Prérequis

- Java 25
- Docker (base PostgreSQL et tests)

## Lancer

```bash
cp .env.example .env   # puis choisir un mot de passe
docker compose up --build
```

L'application répond sur http://localhost:8080 et le contrat d'API sur http://localhost:8080/swagger-ui.html.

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
**Limite actuelle :** les liens des articles utilisent encore des données de démonstration.
Une suggestion réelle peut donc aboutir à une erreur `ARTICLE_NOT_FOUND` au chargement
du graphe. La validation de ce parcours complet dépend de SCRUM-97 et SCRUM-98.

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
