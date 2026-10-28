package fr.atlas.atlas.persistence.repository;

import java.util.Collection;

public interface LinkBatchRepository {

	int insertIgnoringDuplicates(long sourcePageId, Collection<Long> targetPageIds);

}
