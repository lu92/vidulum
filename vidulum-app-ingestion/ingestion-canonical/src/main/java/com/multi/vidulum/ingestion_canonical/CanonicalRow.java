package com.multi.vidulum.ingestion_canonical;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.common.Money;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What a bank statement becomes when it stops being a file - and nothing more.
 *
 * <p>Seventeen fields, one per column of {@link CanonicalColumns#HEADERS}. This type names; it does
 * not read files, decide whether a date is allowed, or settle a category. Those live in
 * {@code ingestion-intake}, {@code ingestion-staging} and {@code ingestion-category-resolution}
 * respectively, and the Maven boundary is what keeps them out of here.
 *
 * <p><b>Why {@code currency} is a {@code String} and must stay one.</b> {@code CashFlowSkeletonView}
 * carries a typed {@code Currency}, so this looks like an oversight. It is not: a canonical row is
 * the shape of a CSV column, and the contract with the adapter is a column name and a text value.
 * The conversion belongs to staging, where the row's text meets the skeleton's {@code Currency} and
 * where the refusal is decided (task M7). Consumers that want money use {@link #money()} and never
 * touch the text.
 *
 * <p><b>Amount is always positive; {@link #type()} says the direction.</b> A negative amount is a
 * row error, raised by the parser - not something this type normalises away.
 */
public record CanonicalRow(
        /** Optional. When the bank gave none, intake mints one deterministically - import idempotency stands on it. */
        BankTransactionId bankTransactionId,
        /** REQUIRED. When the counterparty column is empty the parser falls back to the title (M14). */
        String name,
        String description,
        String bankCategory,
        /** Always positive. */
        BigDecimal amount,
        /** Text on purpose - see the class note. */
        String currency,
        Type type,
        LocalDate operationDate,
        LocalDate bookingDate,
        String sourceAccountNumber,
        String targetAccountNumber,
        String merchant,
        Double merchantConfidence,
        PaymentMethod paymentMethod,
        TransactionClassification classification,
        String classificationReason,
        String location) {

    private static final String UNCATEGORIZED = "Uncategorized";
    private static final double HIGH_CONFIDENCE = 0.7;

    /** The booking date, or the operation date when the bank gave only one of them. */
    public LocalDate effectiveBookingDate() {
        return bookingDate != null ? bookingDate : operationDate;
    }

    /** The description, or an empty string - never null, so a consumer need not check. */
    public String effectiveDescription() {
        return description == null ? "" : description;
    }

    /**
     * The bank's category, or {@code "Uncategorized"} when it gave none.
     *
     * <p>Only the <i>empty</i> case is defaulted here. A bank category that exists but says nothing
     * useful - "Inne", "Bez kategorii" - is a different problem and a different module's: treating
     * such a word as a match lets one name collect a third of a card statement and skip both the
     * learned patterns and the model (task R9). That list lives with the ladder, not here.
     */
    public String effectiveBankCategory() {
        return bankCategory == null || bankCategory.isBlank() ? UNCATEGORIZED : bankCategory;
    }

    /**
     * What group membership keys on: the merchant when one was extracted, the raw name otherwise.
     *
     * <p><b>This must stay byte-for-byte the same rule as
     * {@code TransactionToCategorize.effectiveMerchant()} in the categorization contract.</b> The
     * engine derives its {@code ContextMapping} pattern from that method and groups by it, so any
     * other definition here makes mapping the engine's answer back onto groups lossy. Compatibility
     * with a foreign module, not a convention - measured in the boundary audit, file 10 section 4.
     */
    public String effectiveMerchant() {
        return merchant != null && !merchant.isBlank() ? merchant : name;
    }

    /**
     * Whether the merchant was extracted with enough confidence to group on it.
     *
     * <p>Mirrors the engine's threshold and its null handling: a confidence without a merchant is
     * not high confidence in anything.
     */
    public boolean hasHighConfidenceMerchant() {
        return merchant != null && !merchant.isBlank()
                && merchantConfidence != null && merchantConfidence >= HIGH_CONFIDENCE;
    }

    /** Whether the merchant column is filled. Not the same question as {@link TransactionClassification#hasMerchant()}. */
    public boolean hasMerchant() {
        return merchant != null && !merchant.isBlank();
    }

    public PaymentMethod effectivePaymentMethod() {
        return paymentMethod == null ? PaymentMethod.OTHER : paymentMethod;
    }

    public TransactionClassification effectiveClassification() {
        return classification == null ? TransactionClassification.UNKNOWN : classification;
    }

    /**
     * Whether the classification word alone settles the category - no model, no question.
     *
     * <p>{@code @JsonIgnore} because Jackson reads an {@code isX()} method on a record as a property:
     * without it this derived value is written into every message as {@code autoCategorizeable} and
     * then refused on the way back, since the canonical constructor has no such parameter. Measured
     * on the protocol's round-trip test, where it failed exactly that way.
     */
    @JsonIgnore
    public boolean isAutoCategorizeable() {
        return effectiveClassification().isAutoCategorizeable();
    }

    /** Whether this row is income or spending at all. */
    public boolean includeInBudget() {
        return effectiveClassification().includeInBudget();
    }

    /**
     * The other party's account, read from whichever column the direction says holds it.
     *
     * <p>With a fallback to the opposite column, because the AI that produces these files does
     * sometimes put the account in the wrong one - a documented behaviour, not a hypothetical. The
     * semantic column is preferred; the other is only consulted when it is empty.
     */
    public String counterpartyAccount() {
        String semantic = type == Type.OUTFLOW ? targetAccountNumber : sourceAccountNumber;
        if (semantic != null && !semantic.isBlank()) {
            return semantic;
        }
        String fallback = type == Type.OUTFLOW ? sourceAccountNumber : targetAccountNumber;
        return fallback == null || fallback.isBlank() ? null : fallback;
    }

    /**
     * The owner's own account, read from whichever column the direction says holds it.
     *
     * <p>The mirror of {@link #counterpartyAccount()}, with the same fallback and for the same
     * documented reason: the AI that produces these files does sometimes put an account in the wrong
     * column. Money going out leaves the owner's account, money coming in arrives at it.
     *
     * <p><b>Not every row in a real statement agrees on this</b>, which is why no caller may assume it
     * is uniform. Measured on the two fixtures: Nest names one account on all 402 rows, Pekao names its
     * main account on 784 of 791 and three other spellings on the remaining seven. A rule demanding
     * that every row match would refuse a legitimate statement.
     */
    public String ownerAccount() {
        String semantic = type == Type.OUTFLOW ? sourceAccountNumber : targetAccountNumber;
        if (semantic != null && !semantic.isBlank()) {
            return semantic;
        }
        String fallback = type == Type.OUTFLOW ? targetAccountNumber : sourceAccountNumber;
        return fallback == null || fallback.isBlank() ? null : fallback;
    }

    /**
     * The amount as money - the one place the two columns become one value.
     *
     * <p><b>Built from the {@code BigDecimal} overload, never from a {@code double}.</b>
     * {@code BigDecimal.valueOf(double)} uses the shortest round-tripping decimal, so {@code 1234.50}
     * comes back as {@code 1234.5}: equal under {@code compareTo}, not under {@code equals}. Three
     * places convert these two columns today; this is the one that will remain, so it is also the one
     * that has to keep the scale.
     */
    public Money money() {
        return Money.of(amount, currency);
    }
}
