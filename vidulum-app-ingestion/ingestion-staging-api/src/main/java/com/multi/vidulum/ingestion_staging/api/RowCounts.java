package com.multi.vidulum.ingestion_staging.api;

/**
 * The counters, without fetching a single row.
 *
 * <p>How the conductor rebuilds what it knows after a recovery: a step whose reply was lost left its
 * effect in the row store, and asking for counts is cheaper than asking for 402 rows to count them.
 *
 * <p>{@code total == valid + duplicate + rejected} always holds - the invariant worth asserting,
 * since the absolute numbers are only facts after a run.
 */
public record RowCounts(int total, int valid, int duplicate, int rejected,
                        int resolved, int imported, int failedToImport) {

    public static RowCounts none() {
        return new RowCounts(0, 0, 0, 0, 0, 0, 0);
    }

    public boolean countersAgree() {
        return total == valid + duplicate + rejected;
    }

    /** Valid rows nobody has settled a category for yet. */
    public int unresolved() {
        return Math.max(0, valid - resolved);
    }
}
