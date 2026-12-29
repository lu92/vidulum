package com.multi.vidulum.ingestion_conductor.api.value;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Objects;

/**
 * What identifies one remembered mapping from a bank's word to a category.
 *
 * <p><b>A carrier, not a validator.</b> It is minted by this application, so unlike
 * {@code CashChangeId} it could in principle check a shape - but there is nothing to check against: a
 * mapping's id has no business meaning and no format anybody outside depends on. Requiring a pattern
 * here would be inventing a rule in order to enforce it.
 *
 * <p>Carries {@code @JsonValue} and {@code @JsonCreator} because a mapping travels in a saga
 * instruction, and a single-component record without them serialises as an object - which is also what
 * breaks it as a map key, the lesson {@code GroupKey} paid for.
 */
public record MappingId(@JsonValue String value) {

    @JsonCreator
    public MappingId {
        Objects.requireNonNull(value, "a mapping without an id cannot be found again - it is required");
        if (value.isBlank()) {
            throw new IllegalArgumentException("a blank mapping id identifies nothing");
        }
    }

    public static MappingId of(String value) {
        return new MappingId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
