package com.multi.vidulum.ingestion_staging.domain;

import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;

import java.util.Collection;
import java.util.List;

/**
 * How this module reaches its own rows.
 *
 * <p><b>Writing lives here and nowhere else.</b> The read-only contract other modules hold
 * ({@code IngestionRowsApi}) has no saving method at all, which is the shape rather than a promise -
 * the module being replaced lets {@code importing} read {@code StagingSessionMongoRepository} in eleven
 * files and {@code classification} call lifecycle methods on another section's entity in six.
 */
public interface DomainIngestionRowRepository {

    /** All of a statement's rows at once - VALIDATE writes 402 documents in one go. */
    List<IngestionRowEntity> saveAll(Collection<IngestionRowEntity> rows);

    IngestionRowEntity save(IngestionRowEntity row);

    List<IngestionRowEntity> findBySession(SessionId sessionId, Collection<ValidationStatus> statuses,
                                           int page, int size);

    long countBySession(SessionId sessionId, Collection<ValidationStatus> statuses);

    List<IngestionRowEntity> findByGroup(SessionId sessionId, String groupKey, int page, int size);

    long countByGroup(SessionId sessionId, String groupKey);

    /** Everything of one session, for the counters and for applying a group's decision. */
    List<IngestionRowEntity> findAllBySession(SessionId sessionId);

    /** Compensation, and only for this session's rows - another session's stay. */
    long deleteBySession(SessionId sessionId);
}
