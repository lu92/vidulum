package com.multi.vidulum.ingestion_conductor.api.command;

import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepCommand;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;

import java.util.Map;

/** Write each group's decision onto its rows: 38 decisions become 381 categorised rows. */
public record ApplyResolutionCommand(
        String sessionId,
        String commandId,
        int attempt,
        Map<GroupKey, Resolution> groupMappings) implements StepCommand {

    public ApplyResolutionCommand {
        groupMappings = groupMappings == null ? Map.of() : Map.copyOf(groupMappings);
    }

    @Override
    public IngestionStep step() {
        return IngestionStep.APPLY_RESOLUTION;
    }
}
