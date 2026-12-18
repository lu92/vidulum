package com.multi.vidulum.ingestion_conductor.api.command;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepCommand;
import com.multi.vidulum.ingestion_conductor.api.value.TypedCategory;

import java.util.List;

/**
 * Take the import back out.
 *
 * <p>By explicit ids rather than "everything this session touched", because the two kinds of thing
 * differ in how reversible they are: cash changes come back while the cash flow is in SETUP, but a
 * category the owner has since used for something else is not ours to delete - and Uncategorized
 * never is.
 */
public record CompensateImportCommand(
        String sessionId,
        String commandId,
        int attempt,
        CashFlowId cashFlowId,
        List<CashChangeId> cashChangeIds,
        List<TypedCategory> categories) implements StepCommand {

    public CompensateImportCommand {
        cashChangeIds = cashChangeIds == null ? List.of() : List.copyOf(cashChangeIds);
        categories = categories == null ? List.of() : List.copyOf(categories);
    }

    @Override
    public IngestionStep step() {
        return IngestionStep.UNIMPORT;
    }

    public boolean touches(CategoryName name, Type type) {
        return categories.contains(new TypedCategory(name, type));
    }
}
