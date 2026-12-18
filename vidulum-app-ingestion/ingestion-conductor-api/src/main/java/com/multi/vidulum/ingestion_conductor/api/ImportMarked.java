package com.multi.vidulum.ingestion_conductor.api;


/** How many stored rows now carry the id of the cash change they became. */
public record ImportMarked(int count) implements StepOutcome {
}
