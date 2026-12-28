package com.multi.vidulum.ingestion_staging.policy;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.PaymentMethod;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Whose account a statement is about, decided by majority rather than by agreement")
class StatementAccountTest {

    private static final String MINE = "PL98124014441111001078171074";
    private static final String SOMEBODY_ELSE = "PL93187010452083105656550001";

    @Test
    @DisplayName("A statement every row agrees on names that account")
    void shouldAnswerTheAccountEveryRowNames() {
        List<CanonicalRow> rows = List.of(out(MINE), out(MINE), out(MINE));

        assertThat(StatementAccount.of(rows))
                .get()
                .extracting(StatementAccount::number, StatementAccount::rowsNaming,
                        StatementAccount::rowsTotal)
                .containsExactly(MINE, 3, 3);
    }

    /**
     * The shape measured on the Pekao fixture: 784 rows name the main account and seven name something
     * else. A rule requiring unanimity would refuse that statement.
     */
    @Test
    @DisplayName("A few rows naming another account do not change whose statement it is")
    void shouldIgnoreAMinorityOfRowsNamingSomethingElse() {
        List<CanonicalRow> rows = List.of(out(MINE), out(MINE), out(MINE), out(MINE),
                out(SOMEBODY_ELSE));

        assertThat(StatementAccount.of(rows)).get()
                .extracting(StatementAccount::number).isEqualTo(MINE);
    }

    @Test
    @DisplayName("Money coming in is read from the target column, money going out from the source")
    void shouldReadTheOwnersAccountFromWhicheverColumnTheDirectionImplies() {
        assertThat(StatementAccount.of(List.of(in(MINE)))).get()
                .extracting(StatementAccount::number).isEqualTo(MINE);
        assertThat(StatementAccount.of(List.of(out(MINE)))).get()
                .extracting(StatementAccount::number).isEqualTo(MINE);
    }

    @Test
    @DisplayName("A statement with no account columns at all answers empty, because silence is not a mismatch")
    void shouldAnswerEmptyWhenNoRowNamesAnAccount() {
        assertThat(StatementAccount.of(List.of(out(null), out("")))).isEmpty();
        assertThat(StatementAccount.of(List.of())).isEmpty();
    }

    @Test
    @DisplayName("The refusal names both accounts and how many rows backed the claim")
    void shouldExplainTheMismatchWithBothNumbers() {
        StatementAccount statement = StatementAccount.of(List.of(out(MINE), out(MINE))).orElseThrow();

        assertThat(statement.mismatchAgainst(SOMEBODY_ELSE))
                .contains(MINE)
                .contains(SOMEBODY_ELSE)
                .contains("2 of 2");
    }

    private static CanonicalRow out(String source) {
        return row(source, null, Type.OUTFLOW);
    }

    private static CanonicalRow in(String target) {
        return row(null, target, Type.INFLOW);
    }

    private static CanonicalRow row(String source, String target, Type type) {
        return new CanonicalRow(BankTransactionId.of("TXN" + source + target + type),
                "name", null, "bankCategory", new BigDecimal("10.00"), "PLN", type,
                LocalDate.of(2025, 3, 1), null, source, target, null, null,
                PaymentMethod.TRANSFER, TransactionClassification.UNKNOWN, null, null);
    }
}
