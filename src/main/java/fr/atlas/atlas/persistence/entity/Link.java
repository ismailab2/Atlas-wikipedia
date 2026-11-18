package fr.atlas.atlas.persistence.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Objects;

/**
 * Un lien d'un article vers un autre : un arc du graphe.
 * <p>
 * Le lien ne référence les articles que par leur identifiant : reconstruire le graphe n'a besoin que des
 * identifiants, et les liens sont écrits en masse par lots SQL (ADR-07), pas via des associations JPA.
 */
@Entity
@Table(name = "link")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Link {

	@EmbeddedId
	private LinkId id;

	public Link(long sourcePageId, long targetPageId) {
		this.id = new LinkId(sourcePageId, targetPageId);
	}

	public long getSourcePageId() {
		return id.sourcePageId();
	}

	public long getTargetPageId() {
		return id.targetPageId();
	}

	@Override
	public boolean equals(Object o) {
		return this == o || (o instanceof Link other && Objects.equals(id, other.id));
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(id);
	}

	@Override
	public String toString() {
		return "Link[" + id.sourcePageId() + " -> " + id.targetPageId() + "]";
	}

}
