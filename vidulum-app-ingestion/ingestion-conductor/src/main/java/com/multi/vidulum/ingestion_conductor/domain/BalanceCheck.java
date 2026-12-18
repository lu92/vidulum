package com.multi.vidulum.ingestion_conductor.domain;

import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_conductor.api.value.BalanceSource;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Whether what we hold agrees with what the bank says - checked after <b>every</b> upload, not once
 * per cash flow.
 *
 * <p>{@code asOf} is the date of the last operation in the file, never today. A balance as of today
 * would cover transactions the file does not contain; they arrive in the next statement and the same
 * money is counted twice.
 *
 * @param calculatedBalance computed by cash flow, never here - a consumer handed the bare number
 *                          starts correcting the difference itself, which cements an error instead of
 *                          showing it
 * @param adjustmentCashChangeId null until the owner explicitly consents. An adjustment is a real
 *                               transaction with no counterpart at the bank
 */
public record BalanceCheck(
        BalanceSource source,
        LocalDate asOf,
        Money declaredBalance,
        Money calculatedBalance,
        Money difference,
        String adjustmentCashChangeId,
        Instant checkedAt) {

    public boolean agrees() {
        return difference != null && difference.getAmount().signum() == 0;
    }

    /** Whether the owner has been shown a difference and not yet done anything about it. */
    public boolean awaitsDecision() {
        return !agrees() && adjustmentCashChangeId == null;
    }
}
