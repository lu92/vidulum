package com.multi.vidulum.ingestion_intake;

import com.multi.vidulum.ingestion_canonical.PaymentMethod;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("A Polish operation type says how the money moved")
class PolishBankPaymentMethodsTest {

    @ParameterizedTest
    @CsvSource({
            "TRANSAKCJA KARTĄ PŁATNICZĄ, CARD",
            "PŁATNOŚĆ BLIK, BLIK",
            "POLECENIE ZAPŁATY, DIRECT_DEBIT",
            "ZLECENIE STAŁE, STANDING_ORDER",
            "WYPŁATA Z BANKOMATU, CASH",
            "PRZELEW ELIXIR, TRANSFER"
    })
    void shouldRecognisePolishOperationTypes(String operationType, PaymentMethod expected) {
        assertThat(PolishBankPaymentMethods.fromOperationType(operationType)).isEqualTo(expected);
    }

    /**
     * Freezes the order of the checks. The bank is describing a transfer whose destination happens to
     * be a card, so TRANSFER is the honest reading - and any reordering of the rules changes it.
     */
    @Test
    void shouldPreferCardOverTransferWhenBothWordsPresent() {
        assertThat(PolishBankPaymentMethods.fromOperationType("PRZELEW NA KARTĘ"))
                .isEqualTo(PaymentMethod.TRANSFER);
        assertThat(PolishBankPaymentMethods.fromOperationType("WYPŁATA Z BANKOMATU KARTĄ"))
                .isEqualTo(PaymentMethod.CASH);
    }

    @Test
    void shouldAnswerOtherForNullAndBlank() {
        assertThat(PolishBankPaymentMethods.fromOperationType(null)).isEqualTo(PaymentMethod.OTHER);
        assertThat(PolishBankPaymentMethods.fromOperationType("")).isEqualTo(PaymentMethod.OTHER);
        assertThat(PolishBankPaymentMethods.fromOperationType("   ")).isEqualTo(PaymentMethod.OTHER);
        assertThat(PolishBankPaymentMethods.fromOperationType("CRYPTO")).isEqualTo(PaymentMethod.OTHER);
    }
}
