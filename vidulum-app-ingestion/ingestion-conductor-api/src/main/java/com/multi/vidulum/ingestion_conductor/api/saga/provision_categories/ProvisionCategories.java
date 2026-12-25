package com.multi.vidulum.ingestion_conductor.api.saga.provision_categories;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.value.CategoryPlan;

/**
 * Create the categories the import will need - a step of its own, with its own reply.
 *
 * <p>In the module this replaces it is a phase inside {@code start_import} whose failure is swallowed
 * by {@code catch (Exception) { log.warn; processed++; }}, after which every row of that category
 * fails one by one in the next phase: one failure reported as N. Here a failure is
 * {@code StepReply(FAILED)}, the import does not start, and what was already created is recorded for
 * compensation.
 */
public record ProvisionCategories(
        String sessionId,
        String instructionId,
        int attempt,
        CashFlowId cashFlowId,
        CategoryPlan plan) implements SagaInstruction {

    public ProvisionCategories {
        plan = plan == null ? CategoryPlan.empty() : plan;
    }

    @Override
    public IngestionStep step() {
        return IngestionStep.PROVISION_CATEGORIES;
    }
}
