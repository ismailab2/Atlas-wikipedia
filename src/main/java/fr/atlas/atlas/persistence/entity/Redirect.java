package fr.atlas.atlas.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;

/**
 * Un titre qui mène à un autre article (« USA » → États-Unis).
 */
@Entity
@Table(name = "redirect")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Redirect {

	@Id
	@Column(name = "from_title")
	private String fromTitle;

	@Column(name = "to_page_id", nullable = false)
	private Long toPageId;

	@Column(name = "fetched_at", nullable = false)
	private Instant fetchedAt;

	public Redirect(String fromTitle, long toPageId, Instant fetchedAt) {
		this.fromTitle = Objects.requireNonNull(fromTitle, "fromTitle");
		redirectTo(toPageId, fetchedAt);
	}

	/** La redirection a été revérifiée sur Wikipédia ; sa cible a pu changer. */
	public void redirectTo(long toPageId, Instant fetchedAt) {
		this.toPageId = toPageId;
		this.fetchedAt = Objects.requireNonNull(fetchedAt, "fetchedAt");
	}

	@Override
	public boolean equals(Object o) {
		return this == o || (o instanceof Redirect other && Objects.equals(fromTitle, other.fromTitle));
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(fromTitle);
	}

	@Override
	public String toString() {
		return "Redirect[" + fromTitle + " -> " + toPageId + "]";
	}

}
