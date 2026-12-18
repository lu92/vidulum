package com.multi.vidulum.ingestion_conductor.api;


/** How many staged rows were thrown away. */
public record RowsDiscarded(int count) implements StepOutcome {
}
