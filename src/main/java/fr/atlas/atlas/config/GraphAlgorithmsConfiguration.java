package fr.atlas.atlas.config;

import fr.atlas.atlas.service.algos.DefaultGraphAlgorithms;
import fr.atlas.atlas.service.algos.GraphAlgorithms;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Déclare les algorithmes de graphe comme bean Spring. Le paquet {@code service.algos} reste en Java pur
 * (ADR-06) : c'est ici, et non dans les classes d'algorithmes, que Spring intervient.
 */
@Configuration
public class GraphAlgorithmsConfiguration {

	@Bean
	public GraphAlgorithms graphAlgorithms() {
		return new DefaultGraphAlgorithms();
	}

}
