package fr.atlas.atlas.service.stub;

import fr.atlas.atlas.dto.LinkDto;

import java.util.List;
import java.util.Map;

/**
 * Un petit graphe fictif, tiré des exemples du contrat d'API, partagé par les services simulés.
 */
final class StubData {

	static final long MOTEUR = 43029;
	static final long DIESEL = 49492;
	static final long OXYGENE = 2277;
	static final long CULASSE = 1230549;
	static final long PISTON = 3772710;
	static final long MOTEUR_HOMONYMIE = 1092021;

	static final Map<Long, LinkDto> ARTICLES = Map.of(
			MOTEUR, new LinkDto(MOTEUR, "Moteur", false),
			DIESEL, new LinkDto(DIESEL, "Moteur Diesel", false),
			OXYGENE, new LinkDto(OXYGENE, "Oxygène", false),
			CULASSE, new LinkDto(CULASSE, "Culasse (moteur)", false),
			PISTON, new LinkDto(PISTON, "Piston (mécanique)", false),
			MOTEUR_HOMONYMIE, new LinkDto(MOTEUR_HOMONYMIE, "Moteur (homonymie)", true));

	static final Map<Long, List<Long>> LINKS = Map.of(
			MOTEUR, List.of(DIESEL, OXYGENE, CULASSE, PISTON, MOTEUR_HOMONYMIE),
			DIESEL, List.of(OXYGENE, PISTON, CULASSE),
			PISTON, List.of(MOTEUR, CULASSE));

	private StubData() {
	}

}
