package com.multi.vidulum.ingestion_conductor.api;


/** What undoing the import actually removed - real numbers, not a flag. */
public record ImportCompensated(int cashChangesDeleted, int categoriesDeleted) implements StepOutcome {
}
