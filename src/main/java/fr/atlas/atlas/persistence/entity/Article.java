package fr.atlas.atlas.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.time.Duration;
import java.util.Objects;

/**
 * Un article Wikipédia : un nœud du graphe.
 * <p>
 * Un article découvert via les liens d'un autre n'a que son identifiant, son titre et l'indicateur
 * d'homonymie ; le résumé est rempli quand l'utilisateur ouvre le panneau de détails.
 */
@Entity
@Table(name = "article")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Article {

	/** Identifiant Wikipédia ({@code pageid}), fourni par Wikipédia et jamais généré. */
	@Id
	@Column(name = "page_id")
	private Long pageId;

	@Column(name = "title", nullable = false, unique = true)
	private String title;

	@Column(name = "is_disambiguation", nullable = false)
	private boolean disambiguation;

	@Column(name = "description")
	private String description;

	@Column(name = "extract", columnDefinition = "TEXT")
	private String extract;

	@Column(name = "thumbnail_url")
	private String thumbnailUrl;

	@Column(name = "wikipedia_url")
	private String wikipediaUrl;

	/** Dernière modification de l'article sur Wikipédia. */
	@Column(name = "last_modified_at")
	private Instant lastModifiedAt;

	/** Date de récupération des informations de référence de l'article sur Wikipédia. */
	@Column(name = "article_fetched_at")
	private Instant articleFetchedAt;

	/** Vide tant que les liens de l'article n'ont jamais été récupérés. */
	@Column(name = "links_fetched_at")
	private Instant linksFetchedAt;

	/** Vide tant que le résumé n'a jamais été récupéré. */
	@Column(name = "summary_fetched_at")
	private Instant summaryFetchedAt;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	public Article(long pageId, String title, boolean disambiguation) {
		this.pageId = pageId;
		this.title = Objects.requireNonNull(title, "title");
		this.disambiguation = disambiguation;
		this.articleFetchedAt = Instant.now();
	}

	/** L'article a été renommé sur Wikipédia : son {@code pageid} ne change pas, seul le titre change. */
	public void rename(String newTitle) {
		this.title = Objects.requireNonNull(newTitle, "newTitle");
	}

	public void markAsDisambiguation(boolean disambiguation) {
		this.disambiguation = disambiguation;
	}

	public void applySummary(String description, String extract, String thumbnailUrl, String wikipediaUrl,
			Instant lastModifiedAt, Instant fetchedAt) {
		this.description = description;
		this.extract = extract;
		this.thumbnailUrl = thumbnailUrl;
		this.wikipediaUrl = wikipediaUrl;
		this.lastModifiedAt = lastModifiedAt;
		this.summaryFetchedAt = Objects.requireNonNull(fetchedAt, "fetchedAt");
	}

	public void markLinksFetched(Instant fetchedAt) {
		this.linksFetchedAt = Objects.requireNonNull(fetchedAt, "fetchedAt");
	}

	public void markArticleFetched(Instant fetchedAt) {
		this.articleFetchedAt = Objects.requireNonNull(fetchedAt, "fetchedAt");
	}

	public boolean isExplored() {
		return linksFetchedAt != null;
	}

	public boolean hasFreshArticleData(Instant now, Duration ttl) {
		return articleFetchedAt != null && articleFetchedAt.plus(ttl).isAfter(now);
	}

	@Override
	public boolean equals(Object o) {
		return this == o || (o instanceof Article other && Objects.equals(pageId, other.pageId));
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(pageId);
	}

	@Override
	public String toString() {
		return "Article[" + pageId + ", " + title + "]";
	}

}
