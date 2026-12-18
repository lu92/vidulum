package com.multi.vidulum.ingestion_intake;

import com.multi.vidulum.ingestion_canonical.PaymentMethod;

import java.util.List;
import java.util.Locale;

/**
 * Reads a Polish bank's operation type and says how the money moved.
 *
 * <p><b>Here rather than in the dictionary, because this is parsing.</b> A dictionary names things;
 * guessing CARD from the words "TRANSAKCJA KARTĄ PŁATNICZĄ" is interpretation, and interpretation
 * belongs with the file reader.
 *
 * <p><b>The order of the checks is the rule, not an accident.</b> "PRZELEW NA KARTĘ" contains both a
 * transfer word and a card word; the bank is describing a transfer whose destination is a card, so
 * TRANSFER is the honest answer. Any reordering changes real answers, which is why a test freezes it.
 */
public final class PolishBankPaymentMethods {

    /** Checked in order; first hit wins. The comment on each line is why it sits where it does. */
    private static final List<Rule> RULES = List.of(
            // BLIK names itself and is never ambiguous.
            new Rule(PaymentMethod.BLIK, "BLIK"),
            // An ATM is a cash operation even though its description often mentions a card.
            new Rule(PaymentMethod.CASH, "BANKOMAT", "WYPŁATA GOTÓWK", "WPŁATA GOTÓWK", "GOTÓWK"),
            // Before CARD: the bank is describing a transfer, the card is only its destination.
            new Rule(PaymentMethod.TRANSFER, "PRZELEW", "ELIXIR", "SORBNET", "TRANSFER"),
            new Rule(PaymentMethod.DIRECT_DEBIT, "POLECENIE ZAPŁATY", "ZAPŁATY"),
            new Rule(PaymentMethod.STANDING_ORDER, "ZLECENIE STAŁE", "STAŁE"),
            new Rule(PaymentMethod.CARD, "KARTĄ", "KARTA", "KARTY", "KARTĘ"));

    /**
     * @param operationType as the bank wrote it; null, blank and anything unrecognised answer
     *                      {@link PaymentMethod#OTHER} - a statement is never refused over this
     */
    public static PaymentMethod fromOperationType(String operationType) {
        if (operationType == null || operationType.isBlank()) {
            return PaymentMethod.OTHER;
        }
        String normalized = operationType.toUpperCase(Locale.ROOT);
        for (Rule rule : RULES) {
            for (String word : rule.words()) {
                if (normalized.contains(word)) {
                    return rule.method();
                }
            }
        }
        return PaymentMethod.OTHER;
    }

    private record Rule(PaymentMethod method, String... words) {
    }

    private PolishBankPaymentMethods() {
    }
}
