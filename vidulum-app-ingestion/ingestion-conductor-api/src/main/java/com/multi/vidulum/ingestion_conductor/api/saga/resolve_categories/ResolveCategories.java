package com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.value.CategorySnapshot;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.Suggestion;

import java.util.List;

/**
 * Settle these groups' categories.
 *
 * <p><b>Sent twice, and that is a saving rather than a repetition.</b> Pass one uses only the free
 * ladder - self-transfer, a direct name match, a learned pattern, a stored mapping, the classification
 * word - and CLASSIFY is then asked only about what pass one left open. Pass two re-runs the ladder
 * with the model's suggestions added. The module this replaces asks the model about the whole session,
 * always, without knowing whether it is needed at all.
 *
 * @param pass 1 for the free ladder, 2 for the ladder plus suggestions
 */
public record ResolveCategories(
        String sessionId,
        String instructionId,
        int attempt,
        CashFlowId cashFlowId,
        int pass,
        List<GroupSummary> groups,
        CategorySnapshot categories,
        List<Suggestion> suggestions) implements SagaInstruction {

    public ResolveCategories {
        groups = groups == null ? List.of() : List.copyOf(groups);
        suggestions = suggestions == null ? List.of() : List.copyOf(suggestions);
        if (pass != 1 && pass != 2) {
            throw new IllegalArgumentException("resolve has two passes, got " + pass);
        }
        if (pass == 1 && !suggestions.isEmpty()) {
            throw new IllegalArgumentException("the first pass is the free ladder - it has no suggestions");
        }
    }

    @Override
    public IngestionStep step() {
        return IngestionStep.RESOLVE;
    }
}
