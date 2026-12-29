package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.ingestion_conductor.domain.StepRecord;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * What happens when a step fails, and the three numbers that decide it.
 *
 * <p><b>The seam is sharp and was measured, not guessed</b> (SOLID analysis, journal 2026-12-20): the
 * failure path reads {@code maxAttempts} and knows nothing about the order of the steps, while the
 * success path <b>is</b> that order and never looks at an attempt number. {@code IngestionSaga} already
 * had the two separated into its layers 3 and 4, so this is a move rather than a search for a seam -
 * the same one {@code MaterialityFilter} left by.
 *
 * <p><b>Extracted here, with K13, on purpose.</b> That task gives these numbers an owner in
 * configuration, and taking them out of the saga separately would mean moving them twice.
 *
 * <p><b>What deliberately did not come along: the workaround.</b> A dead classifier is worked around by
 * dispatching RESOLVE a second time, and which step comes next is the order of the process - the one
 * thing this class must not know. So the policy answers <i>whether</i> a step is worked around
 * ({@link #isWorkedAround}) and the saga answers <i>with what</i>. Moving the dispatch here would have
 * made the extraction look tidier and the boundary wrong.
 */
public final class StepFailurePolicy {

    /** Three attempts before a retryable failure becomes a compensation. */
    public static final int DEFAULT_MAX_ATTEMPTS = 3;

    /** After this, a step with no reply is hung rather than slow - task W3 acts on it. */
    public static final Duration DEFAULT_STEP_TIMEOUT = Duration.ofMinutes(5);

    /**
     * After this, compensation is refused even in SETUP.
     *
     * <p>Not a technical limit: by the time an owner has had their statement for an hour they have
     * treated it as theirs, and undoing it silently would take data they have started to rely on.
     */
    public static final Duration DEFAULT_ROLLBACK_WINDOW = Duration.ofHours(1);

    private final int maxAttempts;
    private final Duration stepTimeout;
    private final Duration rollbackWindow;

    public StepFailurePolicy() {
        this(DEFAULT_MAX_ATTEMPTS, DEFAULT_STEP_TIMEOUT, DEFAULT_ROLLBACK_WINDOW);
    }

    public StepFailurePolicy(int maxAttempts, Duration stepTimeout, Duration rollbackWindow) {
        this.maxAttempts = maxAttempts;
        this.stepTimeout = stepTimeout;
        this.rollbackWindow = rollbackWindow;
    }

    /** Whether this failure has another attempt left - the first of the three questions. */
    public boolean shouldRetry(Failure failure, StepRecord running) {
        return failure.retryable() && running.attempt() < maxAttempts;
    }

    /**
     * Whether exhausting this step is worked around rather than fatal.
     *
     * <p>CLASSIFY is the only one, and that is the design: the free ladder has already settled what it
     * could, so a dead model costs the owner a review, not the import. The module this family replaces
     * has no such branch - a failed classification leaves the session claiming unmapped categories and
     * the import never starts.
     */
    public boolean isWorkedAround(IngestionStep step) {
        return step == IngestionStep.CLASSIFY;
    }

    /**
     * The same instruction again, one attempt later.
     *
     * <p><b>The same instruction id</b>, which is what lets a worker recognise a repeat - only the
     * attempt and the step id change. Three steps cannot be rebuilt from the session alone, and
     * {@link SagaInstructions#rebuildableFromTheSession} says which: VALIDATE carries the rows, LEARN the
     * owner's answers, and PARSE has no instruction at all.
     */
    public NextAction retryOf(IngestionSessionEntity session, StepRecord running) {
        if (!SagaInstructions.rebuildableFromTheSession(running.step())) {
            return new NextAction.Ignore("retrying " + running.step() + " is the caller's to rebuild");
        }
        return new NextAction.Dispatch(
                SagaInstructions.forStep(session, running.step(), running.attempt() + 1));
    }

    /**
     * Undo what this session created, in order.
     *
     * <p>UNIMPORT, then UNLEARN, then DISCARD_ROWS - and only the parts that exist. The chain is
     * dispatched one at a time by the caller, because forgetting what an import taught before undoing
     * the import itself would leave a pattern learned from something that no longer exists.
     */
    public NextAction compensationFor(IngestionSessionEntity session, Failure cause) {
        List<SagaInstruction> chain = new ArrayList<>();
        var compensations = session.getCompensations();
        if (!compensations.importedCashChangeIds().isEmpty()
                || !compensations.createdCategoryNames().isEmpty()) {
            chain.add(SagaInstructions.forStep(session, IngestionStep.UNIMPORT, 1));
        }
        if (!compensations.learnedPatternIds().isEmpty()) {
            chain.add(SagaInstructions.forStep(session, IngestionStep.UNLEARN, 1));
        }
        chain.add(SagaInstructions.forStep(session, IngestionStep.DISCARD_ROWS, 1));
        return new NextAction.Compensate(chain, cause);
    }

    /** When a step started at {@code startedAt} stops being slow and starts being hung. */
    public Instant deadlineFor(Instant startedAt) {
        return startedAt.plus(stepTimeout);
    }

    /** Until when an import may still be undone. */
    public Instant rollbackDeadline(Instant importedAt) {
        return importedAt.plus(rollbackWindow);
    }
}
