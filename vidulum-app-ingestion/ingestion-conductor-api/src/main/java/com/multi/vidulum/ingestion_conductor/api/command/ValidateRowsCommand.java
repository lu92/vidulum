package com.multi.vidulum.ingestion_conductor.api.command;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.BankAccountId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.Currency;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepCommand;

import java.util.List;

/**
 * The only command that carries the rows themselves.
 *
 * <p>Row data travels by reference and group data by value: this command brings the rows in, and from
 * then on only the {@code sessionId} travels - because there are ~38 groups where there are 402 rows.
 * It is also the only command split into chunks, since 402 rows do not fit a broker's message limit
 * as comfortably as 38 groups do.
 *
 * <p>The account and currency ride along so that staging can refuse a statement belonging to another
 * account (M8) and a row in a currency the cash flow does not hold (M7) - both read off the skeleton
 * by the conductor, so the worker needs no call of its own.
 */
public record ValidateRowsCommand(
        String sessionId,
        String commandId,
        int attempt,
        CashFlowId cashFlowId,
        UserId owner,
        BankAccountId cashFlowAccount,
        Currency cashFlowCurrency,
        int chunkIndex,
        int chunkCount,
        List<CanonicalRow> rows) implements StepCommand {

    public ValidateRowsCommand {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    @Override
    public IngestionStep step() {
        return IngestionStep.VALIDATE;
    }

    @JsonIgnore
    public boolean isLastChunk() {
        return chunkIndex == chunkCount - 1;
    }
}
