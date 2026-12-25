package com.multi.vidulum.ingestion_conductor.api;

/**
 * The steps a session goes through, forward and back.
 *
 * <p>{@link #PARSE} is the one step with no instruction and no handler: {@code ingestion-intake} is a
 * leaf with no storage and no Spring, so the conductor calls it in process. Giving it a topic would
 * buy nothing and cost a round trip through a broker for a pure function.
 */
public enum IngestionStep {

    /** In process, no instruction - see the class note. */
    PARSE,
    VALIDATE,
    RESOLVE,
    CLASSIFY,
    LEARN,
    APPLY_RESOLUTION,
    PROVISION_CATEGORIES,
    IMPORT,
    MARK_IMPORTED,
    CONFIRM_BALANCE,

    // Compensating steps. Named per phase rather than hidden behind one flag, because the phases
    // differ in how reversible they are: cash changes come back while the cash flow is in SETUP,
    // learned patterns always, and mappings are knowledge about a bank that we keep on purpose.
    UNIMPORT,
    UNLEARN,
    DISCARD_ROWS;

    /** Whether this step undoes another one. */
    public boolean isCompensating() {
        return this == UNIMPORT || this == UNLEARN || this == DISCARD_ROWS;
    }

    /** Whether a worker is asked by instruction, rather than the conductor doing it itself. */
    public boolean isDispatched() {
        return this != PARSE;
    }
}
