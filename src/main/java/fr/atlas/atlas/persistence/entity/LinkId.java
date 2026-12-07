package fr.atlas.atlas.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;

/**
 * Clé d'un lien : le couple (article qui cite, article cité).
 */
@Embeddable
public record LinkId(
		@Column(name = "source_page_id") long sourcePageId,
		@Column(name = "target_page_id") long targetPageId
) implements Serializable {

	public LinkId {
		if (sourcePageId == targetPageId) {
			throw new IllegalArgumentException("Un article ne peut pas se citer lui-même : " + sourcePageId);
		}
	}

}
