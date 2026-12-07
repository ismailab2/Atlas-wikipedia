package fr.atlas.atlas;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Démarre un PostgreSQL jetable pour les tests : ils ne dépendent pas de Docker Compose.
 * En CI, le runner GitLab ne peut pas lancer de conteneur : la base est fournie par un service GitLab,
 * et {@code atlas.testcontainers.enabled=false} désactive ce conteneur.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	@Bean
	@ServiceConnection
	@ConditionalOnProperty(name = "atlas.testcontainers.enabled", matchIfMissing = true)
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer("postgres:16");
	}

}
