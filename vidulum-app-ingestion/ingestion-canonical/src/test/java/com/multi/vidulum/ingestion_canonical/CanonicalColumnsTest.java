package com.multi.vidulum.ingestion_canonical;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("The canonical header is the text contract with the adapter")
class CanonicalColumnsTest {

    @Test
    void shouldListSeventeenHeadersInOrder() {
        assertThat(CanonicalColumns.HEADERS).containsExactly(
                "bankTransactionId", "name", "description", "bankCategory", "amount", "currency",
                "type", "operationDate", "bookingDate", "sourceAccountNumber", "targetAccountNumber",
                "merchant", "merchantConfidence", "paymentMethod", "classification",
                "classificationReason", "location");
        assertThat(CanonicalColumns.HEADERS).hasSize(17);
    }
}
