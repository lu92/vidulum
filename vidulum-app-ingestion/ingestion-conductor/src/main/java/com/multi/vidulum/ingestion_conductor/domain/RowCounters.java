package com.multi.vidulum.ingestion_conductor.domain;

/**
 * What became of the rows.
 *
 * <p>{@code total == valid + duplicate + rejected} always holds; the absolute numbers are facts only
 * after a run, which is why anything asserting on these should assert the invariant.
 */
public record RowCounters(int total, int parsed, int valid, int duplicate, int rejected,
                          int resolved, int unresolved, int imported, int failedToImport) {

    public static RowCounters none() {
        return new RowCounters(0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    public boolean countersAgree() {
        return total == valid + duplicate + rejected;
    }
}
