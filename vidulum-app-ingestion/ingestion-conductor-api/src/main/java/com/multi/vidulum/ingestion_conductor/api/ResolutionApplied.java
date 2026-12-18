package com.multi.vidulum.ingestion_conductor.api;


/** How many rows received a category once the group decisions were written down. */
public record ResolutionApplied(int rowsResolved, int rowsStillUnresolved) implements StepOutcome {
}
