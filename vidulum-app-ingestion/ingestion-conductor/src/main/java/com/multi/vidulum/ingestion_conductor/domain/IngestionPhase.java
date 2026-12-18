package com.multi.vidulum.ingestion_conductor.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Where a session is in its life. <b>One state machine, where the module this replaces keeps three.</b>
 *
 * <p>There, {@code StagingSessionStatus}, {@code ClassificationStatus} and {@code ImportJobStatus}
 * run side by side, and {@code recalculateStatus()} derives the first from counters <i>and</i> from
 * the second while the third lives on its own. When classification fails, the classification status
 * says so and the session status stays on {@code HAS_UNMAPPED_CATEGORIES} - because that enum has no
 * failed state at all - so the screen has nothing to say "something went wrong" with.
 *
 * <p>{@link #FAILED} exists here, and so does the distinction between failing and having been undone.
 *
 * <p><b>The balance check adds no phase.</b> When a statement carries no balance the session sits in
 * {@link #IMPORTED} with an empty check: the import is finished and the money is in the cash flow, so
 * waiting for a checksum must not look like an unfinished import - and the saga has nothing left to do.
 */
public enum IngestionPhase {

    RECEIVED,
    PARSED,
    VALIDATED,
    CLASSIFIED,
    RESOLVED,
    /** Waiting for a person. The one phase whose exit may be a clock rather than an answer. */
    AWAITING_DECISION,
    PROVISIONING_CATEGORIES,
    IMPORTING,

    // ——— terminal from here down
    IMPORTED,
    /** Some rows did not go in. A result, not a failure: the owner can attest the rest or retry. */
    PARTIALLY_IMPORTED,
    FAILED,
    COMPENSATED,
    /** Assigned by the scheduler, never faked by a TTL deleting the document. */
    EXPIRED,
    /** The owner walked away, or the cash flow left SETUP and the session is no longer undoable. */
    ABANDONED;

    private static final Set<IngestionPhase> TERMINAL = EnumSet.of(
            IMPORTED, PARTIALLY_IMPORTED, FAILED, COMPENSATED, EXPIRED, ABANDONED);

    public boolean isTerminal() {
        return TERMINAL.contains(this);
    }

    /** Whether anything reached the cash flow - what decides if compensation has work to do. */
    public boolean reachedTheCashFlow() {
        return this == IMPORTED || this == PARTIALLY_IMPORTED;
    }
}
