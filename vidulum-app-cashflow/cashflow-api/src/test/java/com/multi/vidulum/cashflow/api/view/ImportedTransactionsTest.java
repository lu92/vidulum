package com.multi.vidulum.cashflow.api.view;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.common.CashChangeId;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The indexed collection, and why it is one.
 *
 * <p>It replaced a {@code Set<String>} of source ids. The set answered the only question anyone
 * asked - "seen this before?" - but could say nothing about the answer, which is how
 * {@code DuplicateInfoJson.duplicateOf} came to hold the id of the row being examined rather than
 * the one it collides with.
 *
 * <p>A {@code Set<ImportedTransaction>} would have fixed the data and broken the ergonomics:
 * {@code contains} on a set of records needs the whole record, so every consumer would build this
 * index itself. Hence a type that carries it.
 */
class ImportedTransactionsTest {

    private static final BankTransactionId NEST_A = BankTransactionId.of("NEST-A");
    private static final BankTransactionId NEST_B = BankTransactionId.of("NEST-B");
    private static final BankTransactionId NEST_C = BankTransactionId.of("NEST-C");

    private static ImportedTransactions two() {
        return new ImportedTransactions(Map.of(
                NEST_A, CashChangeId.of("CC1000000001"),
                NEST_B, CashChangeId.of("CC1000000002")));
    }

    @Test
    void answersWhetherASourceTransactionIsAlreadyRecorded() {
        assertThat(two().contains(NEST_A)).isTrue();
        assertThat(two().contains(NEST_C)).isFalse();
    }

    @Test
    void askingAboutNothingIsNotAMatch() {
        assertThat(two().contains(null))
                .as("a staged row with no source id must not collide with everything")
                .isFalse();
        assertThat(two().find(null)).isEmpty();
    }

    @Test
    void handsBackWhatTheSourceTransactionBecame() {
        assertThat(two().find(NEST_B))
                .as("the answer duplicateOf was always supposed to carry")
                .contains(CashChangeId.of("CC1000000002"));
        assertThat(two().find(NEST_C)).isEmpty();
    }

    @Test
    void anEmptyResultMeansNothingWasImportedNotThatNothingExists() {
        assertThat(ImportedTransactions.none().isEmpty()).isTrue();
        assertThat(ImportedTransactions.none().count()).isZero();
        assertThat(ImportedTransactions.none().contains(NEST_A)).isFalse();
    }

    @Test
    void countsSourceTransactionsNotCashChanges() {
        assertThat(two().count())
                .as("hand-entered cash changes have no source id and are simply not here")
                .isEqualTo(2);
        assertThat(two().byBankTransactionId())
                .as("keyed by the bank's id, which is the question - the value is the answer")
                .containsOnlyKeys(NEST_A, NEST_B);
    }

    @Test
    void aNullMapIsTreatedAsEmptyRatherThanExploding() {
        assertThat(new ImportedTransactions(null).isEmpty())
                .as("deserialisation can hand us a null field; a reporting call should not throw")
                .isTrue();
    }

    @Test
    void theIndexIsCopiedSoCallersCannotMutateIt() {
        Map<BankTransactionId, CashChangeId> mutable = new HashMap<>();
        mutable.put(NEST_A, CashChangeId.of("CC1000000001"));
        ImportedTransactions imported = new ImportedTransactions(mutable);

        mutable.put(BankTransactionId.of("NEST-Z"), CashChangeId.of("CC1000000009"));

        assertThat(imported.contains(BankTransactionId.of("NEST-Z")))
                .as("a view of cashflow's state must not change under the caller's feet")
                .isFalse();
        assertThatThrownBy(() -> imported.byBankTransactionId()
                .put(BankTransactionId.of("NEST-Y"), CashChangeId.of("CC1000000008")))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
