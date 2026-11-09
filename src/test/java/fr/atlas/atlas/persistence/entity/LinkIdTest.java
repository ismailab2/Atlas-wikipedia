package fr.atlas.atlas.persistence.entity;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class LinkIdTest {

	@Test
	void refuseUnArticleQuiSeCiteLuiMeme() {
		assertThatIllegalArgumentException().isThrownBy(() -> new LinkId(43029, 43029));
	}

	@Test
	void deuxClesAvecLesMemesArticlesSontEgales() {
		assertThat(new LinkId(43029, 2277)).isEqualTo(new LinkId(43029, 2277));
	}

	@Test
	void leSensDuLienCompte() {
		assertThat(new LinkId(43029, 2277)).isNotEqualTo(new LinkId(2277, 43029));
	}

}
