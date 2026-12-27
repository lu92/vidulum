package com.multi.vidulum.ingestion_canonical;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.cashflow.api.Type;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("A canonical row names what it was given and defaults the rest")
class CanonicalRowTest {

    private static final LocalDate OPERATION_DATE = LocalDate.parse("2025-12-31");

    @Test
    void shouldDefaultEveryOptionalField() {
        CanonicalRow row = rowWithOnlyRequiredFields();

        assertThat(row.effectiveBookingDate()).isEqualTo(OPERATION_DATE);
        assertThat(row.effectiveDescription()).isEmpty();
        assertThat(row.effectiveBankCategory()).isEqualTo("Uncategorized");
        assertThat(row.effectiveMerchant()).isEqualTo("Prowizja za przelew");
        assertThat(row.effectivePaymentMethod()).isEqualTo(PaymentMethod.OTHER);
        assertThat(row.effectiveClassification()).isEqualTo(TransactionClassification.UNKNOWN);
    }

    @Test
    void shouldNotDefaultWhatWasGiven() {
        CanonicalRow row = fullyPopulatedRow();

        assertThat(row.effectiveBookingDate()).isEqualTo(LocalDate.parse("2026-01-02"));
        assertThat(row.effectiveDescription()).isEqualTo("ŻABKA, WARSZAWA, UL. X");
        assertThat(row.effectiveBankCategory()).isEqualTo("Zakupy kartą");
        assertThat(row.effectiveMerchant()).isEqualTo("ŻABKA");
        assertThat(row.effectivePaymentMethod()).isEqualTo(PaymentMethod.CARD);
        assertThat(row.effectiveClassification()).isEqualTo(TransactionClassification.MERCHANT);
    }

    /**
     * The one test that pins the lesson from {@code BigDecimal.valueOf(double)}: equal under
     * {@code compareTo} is not equal under {@code equals}, and only the latter survives storage.
     */
    @Test
    void shouldKeepMoneyScale() {
        CanonicalRow row = rowWithAmount(new BigDecimal("1234.50"));

        assertThat(row.money().getAmount()).isEqualTo(new BigDecimal("1234.50"));
        assertThat(row.money().getCurrency()).isEqualTo("PLN");
    }

    @Test
    void shouldTreatMerchantConfidenceBoundary() {
        assertThat(rowWithMerchantConfidence("ŻABKA", 0.69).hasHighConfidenceMerchant()).isFalse();
        assertThat(rowWithMerchantConfidence("ŻABKA", 0.70).hasHighConfidenceMerchant()).isTrue();
        assertThat(rowWithMerchantConfidence(null, 0.95).hasHighConfidenceMerchant()).isFalse();
    }

    @Test
    void shouldPreferSemanticColumnForCounterparty() {
        CanonicalRow outflow = rowWithAccounts(Type.OUTFLOW, "PL11SOURCE", "PL22TARGET");
        CanonicalRow inflow = rowWithAccounts(Type.INFLOW, "PL11SOURCE", "PL22TARGET");

        assertThat(outflow.counterpartyAccount()).isEqualTo("PL22TARGET");
        assertThat(inflow.counterpartyAccount()).isEqualTo("PL11SOURCE");
    }

    @Test
    void shouldFallBackWhenAiPutAccountInWrongColumn() {
        CanonicalRow outflow = rowWithAccounts(Type.OUTFLOW, "PL11SOURCE", "  ");
        CanonicalRow inflow = rowWithAccounts(Type.INFLOW, null, "PL22TARGET");

        assertThat(outflow.counterpartyAccount()).isEqualTo("PL11SOURCE");
        assertThat(inflow.counterpartyAccount()).isEqualTo("PL22TARGET");
        assertThat(rowWithAccounts(Type.OUTFLOW, null, null).counterpartyAccount()).isNull();
    }

    private static CanonicalRow rowWithOnlyRequiredFields() {
        return new CanonicalRow(null, "Prowizja za przelew", null, null,
                new BigDecimal("10.00"), "PLN", Type.OUTFLOW, OPERATION_DATE, null,
                null, null, null, null, null, null, null, null);
    }

    private static CanonicalRow fullyPopulatedRow() {
        return new CanonicalRow(BankTransactionId.of("FBC0750C18A28987"), "ŻABKA POLSKA 4521", "ŻABKA, WARSZAWA, UL. X",
                "Zakupy kartą", new BigDecimal("21.99"), "PLN", Type.OUTFLOW,
                LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-02"),
                "PL11SOURCE", "PL22TARGET", "ŻABKA", 0.92, PaymentMethod.CARD,
                TransactionClassification.MERCHANT, "retail purchase", "Warszawa");
    }

    private static CanonicalRow rowWithAmount(BigDecimal amount) {
        return new CanonicalRow(null, "Zakup", null, null, amount, "PLN", Type.OUTFLOW,
                OPERATION_DATE, null, null, null, null, null, null, null, null, null);
    }

    private static CanonicalRow rowWithMerchantConfidence(String merchant, double confidence) {
        return new CanonicalRow(null, "ŻABKA POLSKA 4521", null, null, new BigDecimal("21.99"),
                "PLN", Type.OUTFLOW, OPERATION_DATE, null, null, null, merchant, confidence,
                null, null, null, null);
    }

    private static CanonicalRow rowWithAccounts(Type type, String source, String target) {
        return new CanonicalRow(null, "Przelew", null, null, new BigDecimal("100.00"), "PLN", type,
                OPERATION_DATE, null, source, target, null, null, null, null, null, null);
    }
}
