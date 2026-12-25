package com.multi.vidulum.ingestion_conductor.api;

import com.multi.vidulum.shared.ddd.event.IntegrationEvent;

import java.time.Instant;
import java.util.Objects;

/**
 * One envelope for every step's answer, on one topic.
 *
 * <p>One rather than thirteen because the conductor's job with a reply is the same whatever step it
 * came from: match it to a step record, reject it if stale, decide what happens next. Thirteen topics
 * would mean thirteen subscriptions to the same logic.
 *
 * @param stepId identifies the <b>occurrence</b> of a step, because RESOLVE runs twice - the second
 *               pass carries the model's suggestions. A reply whose {@code stepId} is no longer the
 *               current one is ignored, which is how a late answer after compensation does no harm.
 */
public record StepReply(
        String sessionId,
        String stepId,
        IngestionStep step,
        String instructionId,
        StepStatus status,
        /** Null for FAILED and REJECTED. */
        StepOutcome outcome,
        /** Null for SUCCEEDED and PARTIAL. */
        Failure failure,
        Instant occurredAt) implements IntegrationEvent {

    public StepReply {
        Objects.requireNonNull(sessionId, "sessionId is required");
        Objects.requireNonNull(stepId, "stepId is required");
        Objects.requireNonNull(step, "step is required");
        Objects.requireNonNull(instructionId, "instructionId is required");
        Objects.requireNonNull(status, "status is required");
        Objects.requireNonNull(occurredAt, "occurredAt is required");

        boolean failed = status == StepStatus.FAILED || status == StepStatus.REJECTED;
        if (failed && failure == null) {
            throw new IllegalArgumentException(status + " needs a failure saying why");
        }
        if (!failed && failure != null) {
            throw new IllegalArgumentException(status + " must not carry a failure");
        }
        if (!failed && outcome == null) {
            throw new IllegalArgumentException(status + " needs an outcome");
        }
        if (failed && outcome != null) {
            throw new IllegalArgumentException(status + " must not carry an outcome");
        }
        // The distinction the whole retry policy rests on: REJECTED means "not allowed", so a
        // retryable REJECTED would have the saga retry something that cannot start working.
        if (status == StepStatus.REJECTED && failure.retryable()) {
            throw new IllegalArgumentException(
                    "a REJECTED reply cannot be retryable - trying again cannot make it allowed");
        }
    }

    public static StepReply succeeded(String sessionId, String stepId, IngestionStep step,
                                      String instructionId, StepOutcome outcome, Instant occurredAt) {
        return new StepReply(sessionId, stepId, step, instructionId, StepStatus.SUCCEEDED, outcome, null,
                occurredAt);
    }

    public static StepReply partial(String sessionId, String stepId, IngestionStep step,
                                    String instructionId, StepOutcome progress, Instant occurredAt) {
        return new StepReply(sessionId, stepId, step, instructionId, StepStatus.PARTIAL, progress, null,
                occurredAt);
    }

    public static StepReply failed(String sessionId, String stepId, IngestionStep step,
                                   String instructionId, Failure failure, Instant occurredAt) {
        return new StepReply(sessionId, stepId, step, instructionId, StepStatus.FAILED, null, failure,
                occurredAt);
    }

    public static StepReply rejected(String sessionId, String stepId, IngestionStep step,
                                     String instructionId, Failure failure, Instant occurredAt) {
        return new StepReply(sessionId, stepId, step, instructionId, StepStatus.REJECTED, null,
                failure.retryable()
                        ? new Failure(failure.code(), failure.message(), false, failure.step())
                        : failure,
                occurredAt);
    }

    /** The topic every reply travels on, whichever step produced it. */
    public static final String TOPIC = "ingestion.reply";
}
