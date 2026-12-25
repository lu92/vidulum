package com.multi.vidulum.ingestion_conductor.domain;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.ingestion_conductor.api.SessionId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * How the conductor reaches its own sessions.
 *
 * <p>A domain-facing interface over the Spring Data one, so that nothing in the saga or the REST
 * layer holds a {@code MongoRepository}. The two questions beyond the obvious are both load-bearing:
 * {@link #activeSessionIdFor} is the guard that keeps two concurrent sessions off one cash flow in SETUP
 * (task S7), and {@link #findBySha256} is what makes starting idempotent - the same bytes uploaded
 * twice are the same session rather than a second import.
 */
public interface DomainIngestionSessionRepository {

    IngestionSessionEntity save(IngestionSessionEntity session);

    Optional<IngestionSessionEntity> findById(SessionId sessionId);

    /** Every session of a cash flow, newest first - what the history list reads. */
    List<IngestionSessionEntity> findByCashFlow(CashFlowId cashFlowId);

    /**
     * The id of this cash flow's unfinished session, if there is one.
     *
     * <p><b>The id and not the session</b>, because the one caller only needs to know whether one is
     * there - loading a whole document to read a single field is work nobody asked for. Not a bare
     * {@code boolean} either: the refusal has to <i>name</i> the running session, since the screen
     * renders it as a link to that session rather than as an error (specification 12).
     *
     * <p>At most one may exist while the cash flow is in SETUP: without {@code deleteImported} on the
     * cash flow contract (task X2), compensation can only undo everything, so two overlapping
     * sessions would make an undo of one an undo of both.
     */
    Optional<SessionId> activeSessionIdFor(CashFlowId cashFlowId);

    /** The session already started from these exact bytes, if any - idempotent start. */
    Optional<IngestionSessionEntity> findBySha256(CashFlowId cashFlowId,
                                                 Fingerprint canonicalCsvFingerprint);

    /**
     * Sessions in a non-terminal phase whose current step has gone past its deadline.
     *
     * <p>What the recovery scheduler asks for (task W3). Today there is no such question, which is why
     * a crashed import leaves a job in PROCESSING forever and the session vanishes after 24 hours.
     */
    List<IngestionSessionEntity> findStalled(Instant deadlineBefore);
}
