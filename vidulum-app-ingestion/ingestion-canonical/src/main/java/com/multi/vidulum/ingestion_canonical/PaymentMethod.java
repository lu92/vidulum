package com.multi.vidulum.ingestion_canonical;

/**
 * How the money moved, as the canonical CSV spells it.
 *
 * <p>A vocabulary, not a guess. Deriving one of these from a Polish bank's operation type
 * ("TRANSAKCJA KARTĄ", "BLIK", "WYPŁATA Z BANKOMATU") is parsing, and parsing lives in
 * {@code ingestion-intake} - a dictionary names things, it does not interpret them.
 */
public enum PaymentMethod {
    CARD, TRANSFER, BLIK, DIRECT_DEBIT, STANDING_ORDER, CASH, OTHER
}
