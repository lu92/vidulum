package com.multi.vidulum.ingestion_conductor.api.value;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.common.CashChangeId;

/** A row and the cash change it became, so staging can mark it and compensation can undo it. */
public record ImportedPair(String rowId, BankTransactionId bankTransactionId,
                           CashChangeId cashChangeId) {
}
