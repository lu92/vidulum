package com.multi.vidulum.ingestion_conductor.api.saga.discard_rows;

import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;

/** Throw away this session's staged rows. The session record itself stays and keeps its failure. */
public record DiscardRows(
        String sessionId,
        String instructionId,
        int attempt) implements SagaInstruction {

    @Override
    public IngestionStep step() {
        return IngestionStep.DISCARD_ROWS;
    }
}
