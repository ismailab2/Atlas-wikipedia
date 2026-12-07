
package fr.atlas.atlas.config;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class WikipediaPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
                    .withInitializer(new ConfigDataApplicationContextInitializer())
                    .withUserConfiguration(TestConfig.class);

    @Test
    void shouldLoadWikipediaPropertiesFromApplicationYml() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            WikipediaProperties properties = context.getBean(WikipediaProperties.class);
            assertThat(properties.getBaseUrl())
                    .isEqualTo("https://fr.wikipedia.org/w/api.php");

            assertThat(properties.getConnectTimeout())
                    .isEqualTo(Duration.ofSeconds(3));

            assertThat(properties.getReadTimeout())
                    .isEqualTo(Duration.ofSeconds(5));

            assertThat(properties.getUserAgent())
                    .isEqualTo("Atlas/0.0.1 (said.toumert@etu.u-bordeaux.fr)");
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(WikipediaProperties.class)
    static class TestConfig {
    }
}
