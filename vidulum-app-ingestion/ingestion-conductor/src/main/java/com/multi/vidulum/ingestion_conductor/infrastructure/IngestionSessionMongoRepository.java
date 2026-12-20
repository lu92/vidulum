package com.multi.vidulum.ingestion_conductor.infrastructure;

import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Spring Data for {@code ingestion_sessions}. Nothing outside this package should name it. */
@Repository
public interface IngestionSessionMongoRepository extends MongoRepository<IngestionSessionEntity, String> {

    List<IngestionSessionEntity> findByCashFlowIdOrderByCreatedAtDesc(String cashFlowId);

    /**
     * Only the ids of a cash flow's sessions in those phases.
     *
     * <p>A projection, because the one caller asks whether a session is running and needs its id to
     * link to - not the document, with its steps, groups and decisions.
     */
    List<SessionIdOnly> findIdByCashFlowIdAndPhaseIn(String cashFlowId,
                                                     Collection<IngestionPhase> phases);

    /** The projection above. Spring Data fills it from the one field it names. */
    interface SessionIdOnly {
        String getSessionId();
    }

    Optional<IngestionSessionEntity> findByCashFlowIdAndCanonicalCsvSha256(String cashFlowId,
                                                                          String canonicalCsvSha256);

    /**
     * Sessions still running whose current step is past its deadline.
     *
     * <p>The deadline sits inside the {@code steps} array, so the filter has to reach into it: a step
     * with no {@code finishedAt} whose {@code deadline} is already behind us. A session holds several
     * step records, and {@code $elemMatch} is what keeps both conditions on the <b>same</b> element -
     * without it a finished early step and a later unfinished one would satisfy the query between
     * them, and every healthy session would look stalled.
     */
    @Query("{ 'phase': { $in: ?0 }, 'steps': { $elemMatch: { 'finishedAt': null, 'deadline': { $lt: ?1 } } } }")
    List<IngestionSessionEntity> findStalled(Collection<IngestionPhase> runningPhases, Instant before);
}
