package com.multi.vidulum.ingestion_conductor.api.saga.classify_groups;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.value.CategorySnapshot;

import java.util.List;

/**
 * Ask the model about the groups nothing free could settle.
 *
 * <p><b>The one instruction that carries keys rather than the data, and it was measured rather than
 * assumed.</b> The categorization contract takes transactions and the engine groups them itself by
 * its own {@code effectiveMerchant()}; sending synthetic group representatives would make that
 * grouping a no-op and report {@code transactionCount == 1} in every suggestion - fields filled with
 * an untruth. So the worker is given the keys and fetches their rows through the read-only staging
 * contract.
 */
public record ClassifyGroups(
        String sessionId,
        String instructionId,
        int attempt,
        CashFlowId cashFlowId,
        String detectedLanguage,
        List<GroupKey> openGroups,
        CategorySnapshot categories) implements SagaInstruction {

    public ClassifyGroups {
        openGroups = openGroups == null ? List.of() : List.copyOf(openGroups);
    }

    @Override
    public IngestionStep step() {
        return IngestionStep.CLASSIFY;
    }
}
