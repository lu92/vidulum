package com.multi.vidulum.ingestion_conductor.domain;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("A fingerprint identifies bytes by their content, and nothing else may pass for one")
class FingerprintTest {

    /** A canonical CSV, because that is the first thing fingerprinted - but the type knows nothing of it. */
    private static final byte[] CANONICAL_CSV = "bankTransactionId,name\nTXN1,Zakup\n"
            .getBytes(StandardCharsets.UTF_8);

    /** The whole point: the same bytes twice must be the same key, or a double-click imports twice. */
    @Test
    void shouldBeTheSameForTheSameBytes() {
        assertThat(Fingerprint.of(CANONICAL_CSV)).isEqualTo(Fingerprint.of(CANONICAL_CSV));
    }

    @Test
    void shouldDifferForOneChangedByte() {
        byte[] almostTheSame = "bankTransactionId,name\nTXN2,Zakup\n".getBytes(StandardCharsets.UTF_8);

        assertThat(Fingerprint.of(CANONICAL_CSV))
                .isNotEqualTo(Fingerprint.of(almostTheSame));
    }

    @Test
    void shouldBeSixtyFourHexCharacters() {
        assertThat(Fingerprint.of(CANONICAL_CSV).value())
                .hasSize(64)
                .matches("[0-9a-f]{64}");
    }

    /** A string of any shape would otherwise be accepted as a digest - the reason this is a type. */
    @Test
    void shouldRefuseAnythingThatIsNotADigest() {
        assertThatThrownBy(() -> new Fingerprint("abc123"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("64 hex characters");
        assertThatThrownBy(() -> new Fingerprint(null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Fingerprint.of(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldFingerprintAnEmptyFileRatherThanRefuseIt() {
        assertThat(Fingerprint.of(new byte[0]).value()).hasSize(64);
    }

    /** The storage layer keeps text; this is the way back, and null stays null. */
    @Test
    void shouldComeBackFromWhatWasStored() {
        Fingerprint fingerprint = Fingerprint.of(CANONICAL_CSV);

        assertThat(Fingerprint.fromStored(fingerprint.value())).isEqualTo(fingerprint);
        assertThat(Fingerprint.fromStored(null)).isNull();
    }

    @Test
    void shouldShortenForLogging() {
        Fingerprint fingerprint = Fingerprint.of(CANONICAL_CSV);

        assertThat(fingerprint.shortened())
                .hasSize(8)
                .isEqualTo(fingerprint.value().substring(0, 8));
    }
}
