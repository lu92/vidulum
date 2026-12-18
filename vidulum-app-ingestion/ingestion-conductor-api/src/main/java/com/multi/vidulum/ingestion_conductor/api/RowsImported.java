package com.multi.vidulum.ingestion_conductor.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;
import com.multi.vidulum.ingestion_conductor.api.value.RejectedRow;

import java.util.List;

/**
 * What reached the cash flow.
 *
 * <p>A non-empty {@link #failed()} is what makes a session {@code PARTIALLY_IMPORTED} rather than
 * {@code IMPORTED} - a result, not a failure: "387 of 402 went in, here are the 15 that did not and
 * why" is something an owner can act on.
 */
public record RowsImported(List<ImportedPair> pairs, List<RejectedRow> failed) implements StepOutcome {

    public RowsImported {
        pairs = pairs == null ? List.of() : List.copyOf(pairs);
        failed = failed == null ? List.of() : List.copyOf(failed);
    }

    @JsonIgnore
    public boolean isComplete() {
        return failed.isEmpty();
    }
}
