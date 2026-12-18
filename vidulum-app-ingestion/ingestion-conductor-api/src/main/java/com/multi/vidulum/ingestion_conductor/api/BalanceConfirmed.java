package com.multi.vidulum.ingestion_conductor.api;

import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_conductor.api.value.BalanceSource;

import java.time.LocalDate;

/**
 * The result of checking what we hold against what the bank says.
 *
 * <p><b>A comparison, not a balance.</b> Cash flow computes the balance and only it has the right to;
 * a consumer handed the bare number starts "correcting" the difference itself, which cements an error
 * instead of showing it.
 *
 * @param asOf the date of the last operation <b>in the file</b>, never today. Ask about today and the
 *             difference covers transactions the file does not contain yet - they arrive in the next
 *             statement and the same money is counted twice.
 * @param adjustmentId null unless the owner explicitly consented to an adjustment. It is an ordinary
 *                     transaction in their cash flow with no counterpart at the bank, so creating it
 *                     unasked hides the problem rather than showing it.
 */
public record BalanceConfirmed(
        BalanceSource source,
        LocalDate asOf,
        Money declaredBalance,
        Money calculatedBalance,
        Money difference,
        CashChangeId adjustmentId) implements StepOutcome {

    public boolean agrees() {
        return difference != null && difference.getAmount().signum() == 0;
    }
}
