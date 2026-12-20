package com.multi.vidulum.ingestion_conductor.api.saga.learn_decisions;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.value.MappingDirective;

import java.util.List;

/**
 * Remember what the owner decided.
 *
 * <p>Runs before the resolution is applied, not after the import, because the second statement from
 * the same bank asking nothing is the single largest saving after grouping - and it only works if the
 * answer becomes both a stored mapping and a learned pattern.
 */
public record LearnDecisions(
        String sessionId,
        String instructionId,
        int attempt,
        CashFlowId cashFlowId,
        List<MappingDirective> directives) implements SagaInstruction {

    public LearnDecisions {
        directives = directives == null ? List.of() : List.copyOf(directives);
    }

    @Override
    public IngestionStep step() {
        return IngestionStep.LEARN;
    }
}
