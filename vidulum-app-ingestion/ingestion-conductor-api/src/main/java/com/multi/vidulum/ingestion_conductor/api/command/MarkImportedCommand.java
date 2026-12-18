package com.multi.vidulum.ingestion_conductor.api.command;

import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepCommand;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;

import java.util.List;

/** Tell the row store which cash change each row became - what compensation later reads. */
public record MarkImportedCommand(
        String sessionId,
        String commandId,
        int attempt,
        List<ImportedPair> pairs) implements StepCommand {

    public MarkImportedCommand {
        pairs = pairs == null ? List.of() : List.copyOf(pairs);
    }

    @Override
    public IngestionStep step() {
        return IngestionStep.MARK_IMPORTED;
    }
}
