# Atlas Wikipédia

Explorer Wikipédia comme un graphe : chaque article est un nœud, chaque lien un arc.
La conception (étude de l'API, architecture, base, contrat d'API, stack) est dans [docs/sprint0.md](docs/sprint0.md).

## Prérequis

- Java 25
- Docker (base PostgreSQL et tests)

## Lancer

```bash
cp .env.example .env   # puis choisir un mot de passe
docker compose up --build
```

L'application répond sur http://localhost:8080 et le contrat d'API sur http://localhost:8080/swagger-ui.html.

Pour développer depuis l'IDE, ne lancer que la base (`docker compose up db`) puis l'application depuis `atlas/` :

```bash
./mvnw spring-boot:run
```

## Tests

```bash
./mvnw test
```

Les tests démarrent leur propre PostgreSQL avec Testcontainers : Docker doit tourner, mais pas Docker Compose.

## Organisation

| Dossier                                   | Contenu                          |
| ----------------------------------------- | -------------------------------- |
| `atlas/`                                  | Application Spring Boot          |
| `atlas/src/main/resources/db/migration/`  | Migrations Flyway (schéma)       |
| `docs/`                                   | Documents de conception          |
