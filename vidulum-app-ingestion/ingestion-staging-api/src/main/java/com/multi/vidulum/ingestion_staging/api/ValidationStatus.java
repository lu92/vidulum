package com.multi.vidulum.ingestion_staging.api;

/**
 * What validation concluded about one row. Three states, each about something factual.
 *
 * <p><b>{@code PENDING_MAPPING} is deliberately absent, and that is a change of model rather than of
 * name.</b> In the module this replaces, a row with no category mapping is "invalid" and blocks the
 * import of the whole statement - on the Pekao file that is 165 groups the owner must settle before
 * anything moves. Here, not being settled yet is a property of the <i>group</i> in the session
 * ({@code GroupRecord.resolution == null}), not a fault of the row. A row is valid, rejected or a
 * duplicate; whether anybody has decided its category is a different question asked elsewhere.
 */
public enum ValidationStatus {

    /** Will be imported. */
    VALID,
    /** Will not be imported, and {@code errors} says why - information, not a failure. */
    REJECTED,
    /** Already in the cash flow; skipped, and the colliding cash change is named. */
    DUPLICATE
}
