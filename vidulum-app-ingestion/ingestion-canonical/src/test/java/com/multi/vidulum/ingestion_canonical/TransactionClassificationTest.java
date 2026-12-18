package com.multi.vidulum.ingestion_canonical;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.EnumSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("A classification word is read leniently and answers three questions")
class TransactionClassificationTest {

    @Test
    void shouldAnswerUnknownForWordsItDoesNotKnow() {
        assertThat(TransactionClassification.fromString("CRYPTO_SWAP"))
                .isEqualTo(TransactionClassification.UNKNOWN);
        assertThat(TransactionClassification.fromString(null))
                .isEqualTo(TransactionClassification.UNKNOWN);
        assertThat(TransactionClassification.fromString("  "))
                .isEqualTo(TransactionClassification.UNKNOWN);
    }

    @Test
    void shouldParseClassificationIgnoringCase() {
        assertThat(TransactionClassification.fromString("bank_fee"))
                .isEqualTo(TransactionClassification.BANK_FEE);
        assertThat(TransactionClassification.fromString(" BANK_FEE "))
                .isEqualTo(TransactionClassification.BANK_FEE);
    }

    /**
     * A loop over {@code values()} rather than five assertions: a new constant must be forced to take
     * a side, instead of inheriting whichever default the implementation happens to have.
     */
    @ParameterizedTest
    @EnumSource(TransactionClassification.class)
    void shouldSayWhichClassificationsSkipTheModel(TransactionClassification classification) {
        Set<TransactionClassification> settledByTheWordAlone = EnumSet.of(
                TransactionClassification.BANK_FEE,
                TransactionClassification.CASH_WITHDRAWAL,
                TransactionClassification.CASH_DEPOSIT,
                TransactionClassification.SELF_TRANSFER,
                TransactionClassification.INTEREST);

        assertThat(classification.isAutoCategorizeable())
                .isEqualTo(settledByTheWordAlone.contains(classification));
    }

    @ParameterizedTest
    @EnumSource(TransactionClassification.class)
    void shouldExcludeOnlySelfTransferFromBudget(TransactionClassification classification) {
        assertThat(classification.includeInBudget())
                .isEqualTo(classification != TransactionClassification.SELF_TRANSFER);
    }

    @ParameterizedTest
    @EnumSource(TransactionClassification.class)
    void shouldSayWhichClassificationsHaveACounterpartyMerchant(TransactionClassification classification) {
        assertThat(classification.hasMerchant())
                .isEqualTo(classification == TransactionClassification.MERCHANT);
    }
}
