package com.multi.vidulum.ingestion_conductor.api;


/**
 * How many learned patterns were forgotten again.
 *
 * <p>The UNLEARN step is the first production caller of
 * {@code TransactionCategorizationApi.forget} - a contract method that has had none since it was
 * written.
 */
public record LearnedForgotten(int patternsForgotten, int mappingsForgotten) implements StepOutcome {
}
