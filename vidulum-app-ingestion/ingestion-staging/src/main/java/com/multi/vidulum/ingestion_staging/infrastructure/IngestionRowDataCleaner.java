package com.multi.vidulum.ingestion_staging.infrastructure;

import com.multi.vidulum.ingestion_staging.domain.IngestionRowEntity;
import com.multi.vidulum.shared.DataCleaner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/**
 * Empties {@code ingestion_rows} at startup.
 *
 * <p><b>{@code remove}, never {@code dropCollection}</b> - and here it is not cosmetic. Dropping takes
 * the TTL index and both compound indexes with it, and the cleaners run moments after startup created
 * them from the annotations; every index would live for a fraction of a second and the first write
 * would recreate the collection bare. The uniqueness that task F1 depends on survived the tests and
 * did not survive the container, for exactly this reason.
 */
@Component
public class IngestionRowDataCleaner implements DataCleaner {

    @Override
    public void clean(MongoTemplate mongoTemplate) {
        mongoTemplate.remove(new Query(), IngestionRowEntity.class);
    }
}
