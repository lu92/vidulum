package com.multi.vidulum.cashflow.api.view;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.common.CashChangeId;

import java.util.Map;
import java.util.Optional;

/**
 * What a cash flow has taken in from elsewhere: the source transaction's id, and what it became here.
 *
 * <p><b>A named type rather than a bare {@code Map}, and the reason is ergonomic rather than
 * aesthetic.</b> Every caller asks the same question - "have I seen this bank transaction before?" -
 * and the index is what keeps the call site the one line it already was:
 *
 * <pre>
 * alreadyImported.find(bankTransactionId).ifPresent(...)
 * </pre>
 *
 * <p>It replaced a {@code Set<String>} of ids. That was enough to answer the question but not to say
 * anything about the answer, which is why {@code DuplicateInfoJson.duplicateOf} once held the id of the
 * row being examined instead of the one it collides with: the existing cash change's id never crossed
 * the boundary. The pair is the point.
 *
 * <h2>Why the value is an id and not a record</h2>
 *
 * <p>It used to be an {@code ImportedTransaction} carrying {@code paidDate}, {@code money} and
 * {@code categoryName} as well, so that a person could verify a claim like "12 of your 402 rows are
 * duplicates". The intent was sound and the consumer never arrived: <b>measured across the whole
 * repository, all five call sites read {@code cashChangeId} and nothing else</b>, and the one task that
 * plans to report duplicates - W5 - asks for "the id of the colliding cash change", not its details.
 *
 * <p>The record also carried {@code sourceId}, which was <b>the map key repeated inside the value</b> -
 * {@code byBankTransactionId.get("TXN1").sourceId()} had to answer {@code "TXN1"} and nothing enforced
 * it. Three unread fields and a duplicated key cost every implementation a mapping function and every
 * test double four invented values; a 402-row statement paid for them on each of two transports.
 *
 * <p>If a screen ever needs the details, they come back <b>with it</b> - which is this repository's
 * rule about contracts, and the reason the fields went rather than stayed on the chance of being
 * wanted.
 *
 * <p><b>Cash changes a person entered by hand are absent</b>, because they have no source id. An empty
 * result therefore means "nothing was imported", not "there is nothing here".
 */
public record ImportedTransactions(Map<BankTransactionId, CashChangeId> byBankTransactionId) {

    public static ImportedTransactions none() {
        return new ImportedTransactions(Map.of());
    }

    public ImportedTransactions {
        byBankTransactionId = byBankTransactionId == null ? Map.of() : Map.copyOf(byBankTransactionId);
    }

    /** Whether this source transaction is already recorded. The question every caller asks. */
    public boolean contains(BankTransactionId bankTransactionId) {
        return bankTransactionId != null && byBankTransactionId.containsKey(bankTransactionId);
    }

    /** The cash change this source transaction became, if it is here at all. */
    public Optional<CashChangeId> find(BankTransactionId bankTransactionId) {
        return bankTransactionId == null ? Optional.empty()
                : Optional.ofNullable(byBankTransactionId.get(bankTransactionId));
    }

    /** How many imported transactions this cash flow holds - handwritten ones are not among them. */
    public int count() {
        return byBankTransactionId.size();
    }

    public boolean isEmpty() {
        return byBankTransactionId.isEmpty();
    }
}
