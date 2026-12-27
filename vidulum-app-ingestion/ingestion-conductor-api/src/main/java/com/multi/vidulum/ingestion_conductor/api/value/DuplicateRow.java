package com.multi.vidulum.ingestion_conductor.api.value;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.common.CashChangeId;

/**
 * A row already in the cash flow, with the cash change it collides with.
 *
 * <p>The existing id is carried so the owner can click it and see for themselves - a real case on the
 * Pekao statement, where the bank reuses one reference number on both sides of an internal transfer.
 */
public record DuplicateRow(String rowId, BankTransactionId bankTransactionId,
                           CashChangeId existingCashChangeId) {
}
