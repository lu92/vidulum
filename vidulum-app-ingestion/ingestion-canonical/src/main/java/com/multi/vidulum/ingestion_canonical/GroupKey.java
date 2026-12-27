package com.multi.vidulum.ingestion_canonical;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.multi.vidulum.cashflow.api.Type;

import java.util.Objects;

/**
 * The unit of work of the whole pipeline: 22 groups where there are 402 rows (measured on the Nest
 * fixture by K12 and again by M4; the design's ~38 was an illustration). A card-heavy statement is
 * another matter - Pekao's 791 rows make 165 groups.
 *
 * <p>Assigned during VALIDATE, read by the conductor, the resolution worker and the classifier. Every
 * question put to the owner is about a group, never a row - that single decision is what turns ~40
 * potential questions into at most seven, and it is worth more than the saga.
 *
 * <p>Three shapes, and the rule that chooses between them lives in {@link #of} so that no caller has
 * to repeat it:
 *
 * <pre>
 * SELF_TRANSFER                                 between the owner's own accounts
 * CLASS|BANK_FEE                                the classification word settles it on its own
 * MERCHANT|ŻABKA|Zakupy kartą|OUTFLOW           everything else
 * </pre>
 *
 * <p><b>The merchant component must be {@link CanonicalRow#effectiveMerchant()}</b>, because that is
 * what the categorization engine groups by: its {@code ContextMapping} is keyed by
 * (pattern, bankCategory) and the pattern comes from the engine's own {@code effectiveMerchant()}.
 * Any other definition makes mapping its answers back onto these groups lossy. Likewise
 * {@code CLASS|<WORD>} matches how its {@code AutoCategorizableSuggestion} is keyed.
 */
public record GroupKey(@JsonValue String value) {

    private static final String SEPARATOR = "|";
    private static final String SELF_TRANSFER = "SELF_TRANSFER";
    private static final String CLASS_PREFIX = "CLASS";
    private static final String MERCHANT_PREFIX = "MERCHANT";

    /**
     * <p>Written as a bare string rather than an object, which is what lets a
     * {@code Map<GroupKey, ...>} cross a topic at all: Jackson needs a key deserialiser for a record
     * key, and the round-trip test failed with exactly that - "cannot find a (Map) Key deserializer".
     * A key that is one string should look like one string.
     */
    @JsonCreator
    public GroupKey {
        Objects.requireNonNull(value, "group key value is required");
        if (value.isBlank()) {
            throw new IllegalArgumentException("group key value must not be blank");
        }
    }

    /** One group for every movement between the owner's own accounts, whoever the counterparty looks like. */
    public static GroupKey selfTransfer() {
        return new GroupKey(SELF_TRANSFER);
    }

    /** The group of rows the classification word alone settles - all bank fees are one question, not forty. */
    public static GroupKey ofClassification(TransactionClassification classification) {
        Objects.requireNonNull(classification, "classification is required");
        return new GroupKey(CLASS_PREFIX + SEPARATOR + classification.name());
    }

    /**
     * The ordinary case: who, under which of the bank's categories, in which direction.
     *
     * <p>Direction is part of the key because a cash flow may hold one word on both sides - "Transfer"
     * as income and as expense - and collapsing them would answer one question with the other's answer.
     */
    public static GroupKey ofMerchant(String merchant, String bankCategory, Type type) {
        Objects.requireNonNull(type, "type is required");
        return new GroupKey(MERCHANT_PREFIX + SEPARATOR + sanitize(merchant)
                + SEPARATOR + sanitize(bankCategory)
                + SEPARATOR + type.name());
    }

    /**
     * The choice rule, in one place.
     *
     * @param selfTransfer what staging concluded by comparing the counterparty against the owner's
     *                     own accounts - a fact this module cannot establish by itself, which is why
     *                     it arrives as an argument rather than being read off the row
     */
    public static GroupKey of(CanonicalRow row, boolean selfTransfer) {
        Objects.requireNonNull(row, "row is required");
        TransactionClassification classification = row.effectiveClassification();
        if (selfTransfer || classification == TransactionClassification.SELF_TRANSFER) {
            return selfTransfer();
        }
        if (classification.isAutoCategorizeable()) {
            return ofClassification(classification);
        }
        return ofMerchant(row.effectiveMerchant(), row.effectiveBankCategory(), row.type());
    }

    /**
     * Keeps a component from forging the key's structure.
     *
     * <p>A merchant name containing the separator would otherwise produce a key with more components
     * than it has, which two different merchants could collide on.
     */
    private static String sanitize(String component) {
        return component == null ? "" : component.replace(SEPARATOR, "/");
    }
}
