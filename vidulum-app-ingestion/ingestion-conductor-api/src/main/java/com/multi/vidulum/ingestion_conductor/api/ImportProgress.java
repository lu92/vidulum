package com.multi.vidulum.ingestion_conductor.api;


/**
 * How far the import has got - the only outcome that travels with {@code StepStatus.PARTIAL}.
 *
 * <p>Progress as session state rather than as a long-running HTTP response: the owner can close the
 * tab and come back. The module this replaces runs the import inside the request thread and emits
 * progress to a topic with no consumer at all.
 */
public record ImportProgress(int imported, int failed, int total) implements StepOutcome {

    public int remaining() {
        return Math.max(0, total - imported - failed);
    }
}
