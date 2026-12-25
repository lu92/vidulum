package com.multi.vidulum.ingestion_conductor.api.saga.import_rows;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;

/**
 * Put the resolved rows into the cash flow.
 *
 * <p>Idempotent by {@code bankTransactionId} through {@code CashFlow.findImported}, which is what
 * makes resuming this step after a lost reply safe - the recovery scheduler reuses the same
 * {@code instructionId} and the rows that already went in do not double.
 *
 * @param progressEvery how many rows between PARTIAL replies; the UI polls once a second during the
 *                      import, so progress has to arrive more often than the screen refreshes
 */
public record ImportRows(
        String sessionId,
        String instructionId,
        int attempt,
        CashFlowId cashFlowId,
        int batchSize,
        int progressEvery) implements SagaInstruction {

    @Override
    public IngestionStep step() {
        return IngestionStep.IMPORT;
    }
}
