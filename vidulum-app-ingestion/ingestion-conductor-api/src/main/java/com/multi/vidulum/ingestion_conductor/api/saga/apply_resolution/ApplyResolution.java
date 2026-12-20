package com.multi.vidulum.ingestion_conductor.api.saga.apply_resolution;

import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;

import java.util.Map;

/** Write each group's decision onto its rows: 38 decisions become 381 categorised rows. */
public record ApplyResolution(
        String sessionId,
        String instructionId,
        int attempt,
        Map<GroupKey, Resolution> groupMappings) implements SagaInstruction {

    public ApplyResolution {
        groupMappings = groupMappings == null ? Map.of() : Map.copyOf(groupMappings);
    }

    @Override
    public IngestionStep step() {
        return IngestionStep.APPLY_RESOLUTION;
    }
}
