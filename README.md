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
