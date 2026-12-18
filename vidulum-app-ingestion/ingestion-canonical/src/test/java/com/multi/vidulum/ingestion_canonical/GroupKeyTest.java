package com.multi.vidulum.ingestion_canonical;

import com.multi.vidulum.cashflow.api.Type;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("A group key is the unit of work, and it agrees with the engine's")
class GroupKeyTest {

    @Test
    void shouldGroupSelfTransferByItself() {
        CanonicalRow row = row("ŻABKA", "Zakupy kartą", Type.OUTFLOW, TransactionClassification.MERCHANT);

        assertThat(GroupKey.of(row, true)).isEqualTo(GroupKey.selfTransfer());
        assertThat(GroupKey.of(row, true).value()).isEqualTo("SELF_TRANSFER");
    }

    @Test
    void shouldGroupAutoCategorizableByClassificationNotMerchant() {
        CanonicalRow kirFee = row("KIR", "Opłaty i prowizje", Type.OUTFLOW, TransactionClassification.BANK_FEE);
        CanonicalRow cardFee = row("MASTERCARD", "Inne", Type.OUTFLOW, TransactionClassification.BANK_FEE);

        assertThat(GroupKey.of(kirFee, false)).isEqualTo(GroupKey.of(cardFee, false));
        assertThat(GroupKey.of(kirFee, false).value()).isEqualTo("CLASS|BANK_FEE");
    }

    @Test
    void shouldGroupMerchantRowsByMerchantAndBankCategory() {
        CanonicalRow bought = row("ŻABKA", "Zakupy kartą", Type.OUTFLOW, TransactionClassification.MERCHANT);
        CanonicalRow transferred = row("ŻABKA", "Przelewy", Type.OUTFLOW, TransactionClassification.MERCHANT);

        assertThat(GroupKey.of(bought, false)).isNotEqualTo(GroupKey.of(transferred, false));
    }

    @Test
    void shouldGroupByNameWhenMerchantMissing() {
        CanonicalRow row = new CanonicalRow(null, "PROWIZJE AUT.", null, "Opłaty", new BigDecimal("10.00"),
                "PLN", Type.OUTFLOW, LocalDate.parse("2025-12-31"), null, null, null,
                null, null, null, TransactionClassification.MERCHANT, null, null);

        assertThat(GroupKey.of(row, false).value()).contains("PROWIZJE AUT.");
    }

    @Test
    void shouldSeparateDirectionsInGroupKey() {
        CanonicalRow out = row("BANK", "Transfer", Type.OUTFLOW, TransactionClassification.MERCHANT);
        CanonicalRow in = row("BANK", "Transfer", Type.INFLOW, TransactionClassification.MERCHANT);

        assertThat(GroupKey.of(out, false)).isNotEqualTo(GroupKey.of(in, false));
    }

    /**
     * The compatibility requirement, stated as a test: whatever the merchant component is, it has to
     * be the row's own {@code effectiveMerchant()} - because that is what the engine's
     * {@code ContextMapping} pattern is derived from.
     */
    @Test
    void shouldKeyMerchantGroupsByEffectiveMerchant() {
        CanonicalRow extracted = row("ŻABKA", "Zakupy kartą", Type.OUTFLOW, TransactionClassification.MERCHANT);
        CanonicalRow rawNameOnly = new CanonicalRow(null, "ŻABKA POLSKA 4521", null, "Zakupy kartą",
                new BigDecimal("21.99"), "PLN", Type.OUTFLOW, LocalDate.parse("2025-12-31"), null,
                null, null, null, null, null, TransactionClassification.MERCHANT, null, null);

        assertThat(GroupKey.of(extracted, false)).isNotEqualTo(GroupKey.of(rawNameOnly, false));
        assertThat(GroupKey.of(extracted, false).value()).contains(extracted.effectiveMerchant());
        assertThat(GroupKey.of(rawNameOnly, false).value()).contains(rawNameOnly.effectiveMerchant());
    }

    /**
     * Not in the specification's table, added because the behaviour is reachable from real data: a
     * merchant name carrying the separator would otherwise produce a key with more components than it
     * has, and two different merchants could collide on it.
     */
    @Test
    void shouldNotLetAMerchantNameForgeTheKeyStructure() {
        CanonicalRow forged = row("A|Zakupy kartą|OUTFLOW", "x", Type.OUTFLOW, TransactionClassification.MERCHANT);
        CanonicalRow plain = row("A", "Zakupy kartą", Type.OUTFLOW, TransactionClassification.MERCHANT);

        assertThat(GroupKey.of(forged, false)).isNotEqualTo(GroupKey.of(plain, false));
    }

    private static CanonicalRow row(String merchant, String bankCategory, Type type,
                                    TransactionClassification classification) {
        return new CanonicalRow(null, "transaction title", null, bankCategory,
                new BigDecimal("21.99"), "PLN", type, LocalDate.parse("2025-12-31"), null,
                null, null, merchant, 0.92, PaymentMethod.CARD, classification, null, null);
    }
}
