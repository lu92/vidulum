package com.multi.vidulum.ingestion_conductor.api;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Objects;

/**
 * Which ingestion session - typed, like every other id in this codebase.
 *
 * <p><b>Why {@link SagaInstruction#sessionId()} is a bare {@code String} and this is not a contradiction:
 * there it is the Kafka partition key</b>, which is what keeps one session's instructions in order, and a
 * partition key is a string by the broker's definition rather than by ours. Everywhere a consumer
 * asks a question about a session - which is what {@code ingestion-staging-api} does - it is this
 * type, because a method taking a {@code String} invites any string.
 */
public record SessionId(@JsonValue String value) {

    @JsonCreator
    public SessionId {
        Objects.requireNonNull(value, "session id is required");
        if (value.isBlank()) {
            throw new IllegalArgumentException("session id must not be blank");
        }
    }

    public static SessionId of(String value) {
        return new SessionId(value);
    }
}
