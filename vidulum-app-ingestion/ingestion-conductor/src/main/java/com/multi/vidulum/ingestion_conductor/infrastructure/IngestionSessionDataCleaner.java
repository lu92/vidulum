package com.multi.vidulum.ingestion_conductor.infrastructure;

import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.shared.DataCleaner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/**
 * Empties {@code ingestion_sessions} at startup.
 *
 * <p><b>{@code remove}, never {@code dropCollection}.</b> Dropping takes the indexes with it, and the
 * cleaners run moments after startup created them from the annotations - so every index would live
 * for a fraction of a second and the first write would recreate the collection bare. One collection,
 * because that is all this subdomain owns; the rows get their own cleaner next to their own entity.
 */
@Component
public class IngestionSessionDataCleaner implements DataCleaner {

    @Override
    public void clean(MongoTemplate mongoTemplate) {
        mongoTemplate.remove(new Query(), IngestionSessionEntity.class);
    }
}
