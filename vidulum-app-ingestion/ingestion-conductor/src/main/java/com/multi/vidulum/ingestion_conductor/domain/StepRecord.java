package com.multi.vidulum.ingestion_conductor.domain;

import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepStatus;

import java.time.Instant;

/**
 * One attempt at one step - what the owner reads as "what is happening".
 *
 * <p>A record per attempt rather than one row per step overwritten: three tries at the import are
 * three of these, so the session can say it retried and why.
 *
 * @param stepId identifies the occurrence, because RESOLVE runs twice
 * @param instructionId the same across retries of this attempt chain - a reply carrying a different one
 *                  belongs to a step that is no longer current and is ignored
 * @param deadline after which the recovery scheduler treats the step as lost. The module this
 *                 replaces has no such field, which is why a crashed import leaves a job in
 *                 PROCESSING forever
 */
public record StepRecord(
        String stepId,
        IngestionStep step,
        StepStatus status,
        int attempt,
        String instructionId,
        String replyId,
        Instant startedAt,
        Instant finishedAt,
        Long durationMs,
        Instant deadline,
        Failure failure) {

    public static StepRecord started(String stepId, IngestionStep step, int attempt,
                                     String instructionId, Instant now, Instant deadline) {
        return new StepRecord(stepId, step, StepStatus.PARTIAL, attempt, instructionId, null, now, null,
                null, deadline, null);
    }

    public StepRecord finished(StepStatus status, String replyId, Failure failure, Instant now) {
        long elapsed = startedAt == null ? 0L : now.toEpochMilli() - startedAt.toEpochMilli();
        return new StepRecord(stepId, step, status, attempt, instructionId, replyId, startedAt, now,
                elapsed, deadline, failure);
    }

    public boolean isOverdue(Instant now) {
        return finishedAt == null && deadline != null && now.isAfter(deadline);
    }
}
