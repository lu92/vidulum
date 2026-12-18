package com.multi.vidulum.ingestion_canonical;

import java.util.List;

/**
 * The canonical CSV header, in the order {@code bank-data-adapter} writes it.
 *
 * <p>Here rather than in a private array inside the parser, because this list <b>is</b> the contract
 * with the adapter: a column name and a vocabulary of words, nothing else. The parser checks an
 * incoming header against it and refuses the file when they disagree; the fixture generator writes
 * it. Two places, one list.
 */
public final class CanonicalColumns {

    public static final String BANK_TRANSACTION_ID = "bankTransactionId";
    public static final String NAME = "name";
    public static final String DESCRIPTION = "description";
    public static final String BANK_CATEGORY = "bankCategory";
    public static final String AMOUNT = "amount";
    public static final String CURRENCY = "currency";
    public static final String TYPE = "type";
    public static final String OPERATION_DATE = "operationDate";
    public static final String BOOKING_DATE = "bookingDate";
    public static final String SOURCE_ACCOUNT_NUMBER = "sourceAccountNumber";
    public static final String TARGET_ACCOUNT_NUMBER = "targetAccountNumber";
    public static final String MERCHANT = "merchant";
    public static final String MERCHANT_CONFIDENCE = "merchantConfidence";
    public static final String PAYMENT_METHOD = "paymentMethod";
    public static final String CLASSIFICATION = "classification";
    public static final String CLASSIFICATION_REASON = "classificationReason";
    public static final String LOCATION = "location";

    /**
     * The seventeen columns, in order.
     *
     * <p>An eighteenth is planned and optional: {@code balanceAfter}, the account balance after this
     * operation (task S19). Nest gives it and its last value is exactly the number the manual test
     * guide tells the owner to retype by hand; Pekao does not give it at all, which is why the field
     * must be nullable and why a silent balance check only works for the banks that provide it.
     */
    public static final List<String> HEADERS = List.of(
            BANK_TRANSACTION_ID,
            NAME,
            DESCRIPTION,
            BANK_CATEGORY,
            AMOUNT,
            CURRENCY,
            TYPE,
            OPERATION_DATE,
            BOOKING_DATE,
            SOURCE_ACCOUNT_NUMBER,
            TARGET_ACCOUNT_NUMBER,
            MERCHANT,
            MERCHANT_CONFIDENCE,
            PAYMENT_METHOD,
            CLASSIFICATION,
            CLASSIFICATION_REASON,
            LOCATION);

    private CanonicalColumns() {
    }
}
