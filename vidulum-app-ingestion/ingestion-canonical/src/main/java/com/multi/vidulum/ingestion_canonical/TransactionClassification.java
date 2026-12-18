package com.multi.vidulum.ingestion_canonical;

/**
 * What kind of transaction this is, in the words the adapter writes into the CSV.
 *
 * <p><b>This enum is deliberately a second copy of {@code bank_data_adapter}'s, not a shared type.</b>
 * The adapter appends a CSV column and ingestion parses it, so the contract between them is a column
 * name and a vocabulary of words - a shared Java type would be a convenience pretending to be a
 * dependency. {@link #fromString} answering {@link #UNKNOWN} for anything it does not recognise is
 * what makes the copy safe: only a text contract lets a producer know words a consumer does not.
 *
 * <p>The copy is kept honest by {@code TransactionClassificationVocabularyTest} (task T10), which is
 * the only test that sees both sides - because the tolerance that makes drift safe also makes it
 * silent.
 *
 * <p>Three questions are asked of this word, and a new constant must take a side on all three. The
 * loops over {@code values()} in the tests are what force that decision instead of letting a new
 * constant inherit someone else's default.
 */
public enum TransactionClassification {

    /** A purchase from somebody. The only kind where the counterparty is a merchant worth learning. */
    MERCHANT,
    /** The bank charging for its own service - there is no second party (see M14). */
    BANK_FEE,
    CASH_WITHDRAWAL,
    CASH_DEPOSIT,
    /** Between the owner's own accounts: real movement, but not income or spending. */
    SELF_TRANSFER,
    INTEREST,
    /** The adapter said nothing, or said a word this side has never heard of. */
    UNKNOWN;

    /**
     * Whether this kind of transaction has a counterparty merchant at all.
     *
     * <p>Not the same question as {@link CanonicalRow#hasMerchant()}, which asks whether the column
     * happens to be filled. A bank fee has no merchant <i>in principle</i>; extracting one from its
     * title would invent a counterparty that does not exist.
     */
    public boolean hasMerchant() {
        return this == MERCHANT;
    }

    /**
     * Whether this word alone settles the category, with no model and no question to the owner.
     *
     * <p>True for everything except {@link #MERCHANT} and {@link #UNKNOWN} - those two are exactly
     * the cases where the word says nothing about which category the row belongs to.
     */
    public boolean isAutoCategorizeable() {
        return this != MERCHANT && this != UNKNOWN;
    }

    /** Whether this row is income or spending. Only a transfer between one's own accounts is neither. */
    public boolean includeInBudget() {
        return this != SELF_TRANSFER;
    }

    /**
     * The constant for {@code value}, or {@link #UNKNOWN} for null, blank and unrecognised words.
     *
     * <p>Never throws, on purpose: the producer is allowed to know words this side does not, and a
     * statement must not be refused because of one.
     */
    public static TransactionClassification fromString(String value) {
        if (value == null || value.isBlank()) {
            return UNKNOWN;
        }
        String normalized = value.trim().toUpperCase();
        for (TransactionClassification candidate : values()) {
            if (candidate.name().equals(normalized)) {
                return candidate;
            }
        }
        return UNKNOWN;
    }
}
