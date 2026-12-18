package com.multi.vidulum.ingestion_conductor.api;

import com.multi.vidulum.ingestion_conductor.api.value.DuplicateRow;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.RejectedRow;

import java.util.List;

/**
 * What validation made of the rows.
 *
 * <p><b>{@link #groups()} is the real product of this step</b>, not the counters: ~38 groups is what
 * turns the rest of the pipeline from per-row into per-group work.
 *
 * <p>The three counters always satisfy {@code total == valid + duplicate + rejected} - an invariant
 * worth asserting instead of an absolute number, since the absolute numbers are only facts after a run.
 */
public record RowsValidated(
        int total,
        int valid,
        int duplicate,
        int rejected,
        List<GroupSummary> groups,
        List<RejectedRow> rejectedRows,
        List<DuplicateRow> duplicates) implements StepOutcome {

    public RowsValidated {
        groups = groups == null ? List.of() : List.copyOf(groups);
        rejectedRows = rejectedRows == null ? List.of() : List.copyOf(rejectedRows);
        duplicates = duplicates == null ? List.of() : List.copyOf(duplicates);
    }

    public boolean countersAgree() {
        return total == valid + duplicate + rejected;
    }
}
