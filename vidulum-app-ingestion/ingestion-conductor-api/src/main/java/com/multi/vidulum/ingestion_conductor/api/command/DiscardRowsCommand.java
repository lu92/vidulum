package com.multi.vidulum.ingestion_conductor.api.command;

import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepCommand;

/** Throw away this session's staged rows. The session record itself stays and keeps its failure. */
public record DiscardRowsCommand(
        String sessionId,
        String commandId,
        int attempt) implements StepCommand {

    @Override
    public IngestionStep step() {
        return IngestionStep.DISCARD_ROWS;
    }
}
