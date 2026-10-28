package fr.atlas.atlas.persistence.repository;

import java.util.Collection;

public interface ArticleBatchRepository {

	record DiscoveredArticle(long pageId, String title, boolean disambiguation) {
	}

	void upsertAll(Collection<DiscoveredArticle> discovered);

}
