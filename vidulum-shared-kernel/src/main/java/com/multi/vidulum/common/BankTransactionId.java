package com.multi.vidulum.common;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Objects;

/**
 * The identity of one line of a bank statement: the bank's own reference, or ours when it gave none.
 *
 * <p>It answers exactly one question - <b>"is this the same operation I have already seen?"</b> - and
 * that is what makes re-uploading a statement a no-op rather than a second import. Everything about the
 * import's idempotency stands on it.
 *
 * <h2>Why it does not validate, unlike {@link CashChangeId}</h2>
 *
 * <p>{@code CashChangeId} is ours to mint, so it can insist on {@code CC} plus ten digits.
 * <b>This one is not.</b> Pekao publishes {@code C992600910921166}, Nest publishes no reference column
 * at all and intake hashes the whole row into {@code FBC0750C18A28987}, and the next bank will do
 * something else again. A pattern here would reject a real statement.
 *
 * <p>Nor may it validate on the way <i>out</i> of storage. That lesson is already written down in this
 * codebase: {@code user_financial_profile} borrowed an IBAN type that re-validated on every read, and
 * one stored value the validator would reject today made a whole profile unreadable. A carrier plus a
 * guard against the empty string is the whole job.
 *
 * <h2>Why it is a type at all</h2>
 *
 * <p>Because it travelled as a bare {@code String} through eleven classes, two transports and a CSV
 * column, next to a {@code CashChangeId} it is routinely paired with - and nothing but a parameter name
 * stopped the two from being swapped. {@code find(bankTransactionId)} answering a
 * {@code CashChangeId} is the whole contract of {@code ImportedTransactions}; with both sides typed,
 * getting it backwards stops compiling.
 *
 * <p><b>Serialised as a bare string</b> ({@link JsonValue}), because it is one: it crosses Kafka inside
 * {@code ValidateRows} and {@code MarkImported}, sits in Mongo inside a stored canonical row, and is
 * the key of an index. A record key that looks like an object needs a key deserialiser nobody wrote -
 * {@code GroupKey} learnt that the hard way, with "cannot find a (Map) Key deserializer".
 */
public record BankTransactionId(@JsonValue String value) {

    @JsonCreator
    public BankTransactionId {
        Objects.requireNonNull(value, "a bank transaction id is what idempotency stands on - it is required");
        if (value.isBlank()) {
            throw new IllegalArgumentException("a blank bank transaction id identifies nothing");
        }
    }

    public static BankTransactionId of(String value) {
        return new BankTransactionId(value);
    }

    /**
     * The same id, or nothing, for a column a bank may have left empty.
     *
     * <p>Intake is the only place entitled to see an absent one: it mints a replacement so that
     * everything downstream can hold a value rather than a maybe.
     */
    public static BankTransactionId orNull(String value) {
        return value == null || value.isBlank() ? null : new BankTransactionId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
