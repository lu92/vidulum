package com.multi.vidulum.ingestion_conductor.api.saga.confirm_balance;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.value.BalanceSource;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Check what we hold against what the bank says, after every upload rather than once per cash flow.
 *
 * <p>When the statement carries a balance column the check costs the owner nothing; when it does not,
 * they are asked - and the question is about {@code asOf}, never about today.
 *
 * @param asOf the date of the last operation <b>in the file</b>. Asking about today makes the
 *             difference cover transactions the file does not contain, which then arrive in the next
 *             statement and get counted a second time.
 * @param createAdjustment only ever true on the owner's explicit consent: an adjustment is a real
 *                         transaction in their cash flow with no counterpart at the bank
 */
public record ConfirmBalance(
        String sessionId,
        String instructionId,
        int attempt,
        CashFlowId cashFlowId,
        LocalDate asOf,
        Money declaredBalance,
        BalanceSource source,
        boolean createAdjustment) implements SagaInstruction {

    public ConfirmBalance {
        Objects.requireNonNull(asOf, "asOf is required - and it is the last operation date in the "
                + "file, never today");
    }

    @Override
    public IngestionStep step() {
        return IngestionStep.CONFIRM_BALANCE;
    }
}
