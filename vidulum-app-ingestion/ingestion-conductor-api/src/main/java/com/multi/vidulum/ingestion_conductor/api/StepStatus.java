package com.multi.vidulum.ingestion_conductor.api;

/** How a step ended. */
public enum StepStatus {
    SUCCEEDED,
    /** Progress, not an ending: the IMPORT step reports one of these every so many rows. */
    PARTIAL,
    /** Something went wrong; {@code Failure.retryable} decides whether the saga tries again. */
    FAILED,
    /** It is not allowed; trying again cannot help. */
    REJECTED;

    public boolean isTerminal() {
        return this != PARTIAL;
    }
}
