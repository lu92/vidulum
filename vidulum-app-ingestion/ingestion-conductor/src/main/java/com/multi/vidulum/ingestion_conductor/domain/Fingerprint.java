package com.multi.vidulum.ingestion_conductor.domain;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * What identifies a blob of bytes by its content: a SHA-256 digest, as 64 hex characters.
 *
 * <p>Deliberately <b>not</b> named after what is being fingerprinted. The first caller is the canonical
 * CSV an ingestion starts from, but the same question - "have I seen these exact bytes before?" - comes
 * up for anything that arrives from outside, so the type says what it is and the <i>variable</i> says
 * what it is of: {@code canonicalCsvFingerprint}, and whatever comes next.
 *
 * <p>A type rather than a {@code String}, for the reason every other id here is one: a method taking a
 * string accepts any string, and this one has a shape and a meaning. The computation lives with the
 * value instead of in whichever handler happens to need it first.
 *
 * <p><b>Where it is used today</b>: as the idempotency key of starting an ingestion. The same bytes for
 * the same cash flow return the session that already exists rather than beginning a second import - a
 * double-click on the upload button is not a second statement.
 *
 * <p><b>Not used to derive the session id</b>, although that would make the idempotency structural. It
 * would also be wrong: an owner who compensates an import and uploads the same file again deserves a
 * new session, not a resurrection of the one they just undid. A lookup can take the session's phase
 * into account; a derived id could not.
 */
public record Fingerprint(String value) {

    private static final int HEX_LENGTH = 64;

    public Fingerprint {
        Objects.requireNonNull(value, "a fingerprint without a value identifies nothing");
        if (value.length() != HEX_LENGTH) {
            throw new IllegalArgumentException(
                    "a SHA-256 digest is " + HEX_LENGTH + " hex characters, got " + value.length());
        }
    }

    /** The fingerprint of these bytes. */
    public static Fingerprint of(byte[] content) {
        Objects.requireNonNull(content, "there is nothing to fingerprint");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return new Fingerprint(HexFormat.of().formatHex(digest.digest(content)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every JVM", e);
        }
    }

    /**
     * A fingerprint as it was stored.
     *
     * <p>{@code IngestionSessionEntity} keeps the hex text rather than this record, the same way it
     * keeps {@code @Id String sessionId} rather than a {@code SessionId}: a single-field record would
     * be stored as a nested document, and both the index and the derived query are on a plain string
     * field. The type lives at the boundary, the text at the storage layer.
     */
    public static Fingerprint fromStored(String stored) {
        return stored == null ? null : new Fingerprint(stored);
    }

    /** The first eight characters, for a log line that has no business carrying sixty-four. */
    public String shortened() {
        return value.substring(0, 8);
    }
}
