package com.multi.vidulum.ingestion_conductor.api.saga.validate_rows;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.BankAccountId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.Currency;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;

import java.util.List;

/**
 * The only instruction that carries the rows themselves.
 *
 * <p>Row data travels by reference and group data by value: this instruction brings the rows in, and from
 * then on only the {@code sessionId} travels - because there are ~38 groups where there are 402 rows.
 * It is also the only instruction split into chunks, since 402 rows do not fit a broker's message limit
 * as comfortably as 38 groups do.
 *
 * <p>The account and currency ride along so that staging can refuse a statement belonging to another
 * account (M8) and a row in a currency the cash flow does not hold (M7) - both read off the skeleton
 * by the conductor, so the worker needs no call of its own.
 *
 * <p><b>{@code ownedAccounts} rides along for a sharper reason.</b> Self-transfer detection needs the
 * owner's own account numbers, and {@code UserFinancialProfileApi} is caller-scoped: {@code list()}
 * takes no owner and answers for whoever is holding the JWT. A background worker holds none, so asking
 * that contract from a Kafka listener would answer for nobody - or, worse, for whoever the thread last
 * belonged to. The conductor asks it where the question is well-formed, in the request that starts the
 * session, and the answer travels here. Measured correction to specification 05, which lists
 * {@code user-financial-profile-api} among staging's dependencies.
 */
public record ValidateRows(
        String sessionId,
        String instructionId,
        int attempt,
        CashFlowId cashFlowId,
        UserId owner,
        BankAccountId cashFlowAccount,
        Currency cashFlowCurrency,
        /** The owner's own accounts, so a transfer between them is not spending - see above. */
        OwnedAccounts ownedAccounts,
        int chunkIndex,
        int chunkCount,
        List<CanonicalRow> rows) implements SagaInstruction {

    public ValidateRows {
        rows = rows == null ? List.of() : List.copyOf(rows);
        ownedAccounts = ownedAccounts == null ? OwnedAccounts.none() : ownedAccounts;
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
