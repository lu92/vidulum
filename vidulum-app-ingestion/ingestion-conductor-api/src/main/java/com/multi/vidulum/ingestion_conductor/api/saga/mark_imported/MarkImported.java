package com.multi.vidulum.ingestion_conductor.api.saga.mark_imported;

import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;

import java.util.List;

/** Tell the row store which cash change each row became - what compensation later reads. */
public record MarkImported(
        String sessionId,
        String instructionId,
        int attempt,
        List<ImportedPair> pairs) implements SagaInstruction {

    public MarkImported {
        pairs = pairs == null ? List.of() : List.copyOf(pairs);
    }

    @Override
    public IngestionStep step() {
        return IngestionStep.MARK_IMPORTED;
    }
}
