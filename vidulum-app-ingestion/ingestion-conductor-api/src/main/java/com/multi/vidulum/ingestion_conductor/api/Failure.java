package com.multi.vidulum.ingestion_conductor.api;

import com.multi.vidulum.common.error.ErrorCode;

import java.util.Objects;

/**
 * Why a step did not succeed.
 *
 * <p><b>{@code code} is mandatory, and that is the point of this type.</b> The module this family
 * replaces threw a nested {@code RuntimeException} with no error code, which
 * {@code ErrorHttpHandler} does not map - so every call site had to translate it and two that forgot
 * answered 500 instead of 404. A failure that cannot be built without a code cannot repeat that.
 *
 * @param retryable whether the same instruction stands a chance next time. A timeout, a 429 or a version
 *                  conflict: yes. A closed cash flow or a date in the future: no - and then the
 *                  reply is {@link StepStatus#REJECTED} rather than {@link StepStatus#FAILED}.
 */
public record Failure(ErrorCode code, String message, boolean retryable, IngestionStep step) {

    public Failure {
        Objects.requireNonNull(code, "a failure without an ErrorCode cannot be answered with - "
                + "ErrorHttpHandler maps the code, and an unmapped exception becomes a 500");
        Objects.requireNonNull(step, "step is required");
    }

    public static Failure retryable(ErrorCode code, String message, IngestionStep step) {
        return new Failure(code, message, true, step);
    }

    public static Failure permanent(ErrorCode code, String message, IngestionStep step) {
        return new Failure(code, message, false, step);
    }
}
