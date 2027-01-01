package com.multi.vidulum.ingestion_category_resolution.infrastructure;

import com.multi.vidulum.shared.DataCleaner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/**
 * The third cleaner of this family, which T11 said would arrive with this task rather than with it.
 *
 * <p><b>Named {@code Ingestion...} because the short name was already taken, and Spring found out before
 * anybody else could.</b> {@code bank_data_ingestion} owns a {@code CategoryMappingDataCleaner} too, and a
 * bean name is derived from the simple class name - so two of them meant
 * {@code ConflictingBeanDefinitionException} and a context that would not start. This is the collision T11
 * predicted when the family entered the bootstrap and did not find; it took a new class to produce it. The
 * family's other two cleaners already carried the prefix, so this is also the naming they set.
 *
 * <p><b>{@code remove}, never {@code dropCollection}.</b> Dropping takes the indexes with it, and the
 * cleaners run moments after startup created them from the annotations - so every index would live for a
 * fraction of a second and the first write would recreate the collection bare. This collection has a
 * unique compound index that the mapping's own identity depends on, so that would not be a slow leak but
 * a silently duplicated mapping.
 */
@Component
public class IngestionCategoryMappingDataCleaner implements DataCleaner {

    @Override
    public void clean(MongoTemplate mongoTemplate) {
        mongoTemplate.remove(new Query(), CategoryMappingEntity.class);
    }
}
