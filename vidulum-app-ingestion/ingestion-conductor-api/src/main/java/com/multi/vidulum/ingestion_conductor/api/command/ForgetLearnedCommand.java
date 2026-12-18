package com.multi.vidulum.ingestion_conductor.api.command;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepCommand;

import java.util.List;

/**
 * Forget what this session learned.
 *
 * <p>Patterns go, because they came from the same decision as the import. Mappings normally stay -
 * they are knowledge about a bank, not about this statement - which is why the two are separate lists
 * rather than one flag.
 */
public record ForgetLearnedCommand(
        String sessionId,
        String commandId,
        int attempt,
        CashFlowId cashFlowId,
        List<String> patternIds,
        List<String> mappingIds) implements StepCommand {

    public ForgetLearnedCommand {
        patternIds = patternIds == null ? List.of() : List.copyOf(patternIds);
        mappingIds = mappingIds == null ? List.of() : List.copyOf(mappingIds);
    }

    @Override
    public IngestionStep step() {
        return IngestionStep.UNLEARN;
    }
}
