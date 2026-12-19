package com.multi.vidulum.ingestion_staging.infrastructure;

import com.multi.vidulum.ingestion_staging.api.ValidationStatus;
import com.multi.vidulum.ingestion_staging.domain.IngestionRowEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

/** Spring Data for {@code ingestion_rows}. Nothing outside this package should name it. */
@Repository
public interface IngestionRowMongoRepository extends MongoRepository<IngestionRowEntity, String> {

    List<IngestionRowEntity> findBySessionIdAndStatusIn(String sessionId,
                                                        Collection<ValidationStatus> statuses,
                                                        Pageable pageable);

    long countBySessionIdAndStatusIn(String sessionId, Collection<ValidationStatus> statuses);

    List<IngestionRowEntity> findBySessionIdAndGroupKey(String sessionId, String groupKey,
                                                        Pageable pageable);

    long countBySessionIdAndGroupKey(String sessionId, String groupKey);

    List<IngestionRowEntity> findBySessionId(String sessionId);

    long deleteBySessionId(String sessionId);
}
