package com.multi.vidulum.ingestion_conductor.api;

import com.multi.vidulum.common.BankAccountId;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Whether a counterparty is the owner themselves.
 *
 * <p>The rule lives with the accounts rather than in the worker that asks, and these are the spellings
 * it has to survive - all three measured on the two real statements.
 */
@DisplayName("An owner's account is theirs however the bank spelled it")
class OwnedAccountsTest {

    private static final OwnedAccounts MINE =
            OwnedAccounts.of(List.of("PL61109010140000071219812874"));

    @Test
    void shouldRecogniseTheIbanItWasGiven() {
        assertThat(MINE.contains(new BankAccountId("PL61109010140000071219812874"))).isTrue();
    }

    /** A Polish NRB: the same account, 26 digits, no country prefix. */
    @Test
    void shouldRecogniseTheNationalNumberWithoutACountryPrefix() {
        assertThat(MINE.contains("61109010140000071219812874")).isTrue();
    }

    /** As a spreadsheet export quotes and spaces it. */
    @Test
    void shouldRecogniseTheSameNumberQuotedAndSpaced() {
        assertThat(MINE.contains("'61 1090 1014 0000 0712 1981 2874")).isTrue();
    }

    /** Both sides carry a prefix, so they are compared in full - no collision across countries. */
    @Test
    void shouldNotCollideTwoCountriesSharingANationalNumber() {
        assertThat(MINE.contains("DE61109010140000071219812874")).isFalse();
    }

    @Test
    void shouldNotRecogniseSomebodyElse() {
        assertThat(MINE.contains("PL93187010452083105656550001")).isFalse();
        assertThat(MINE.contains("PL99STRANGER")).isFalse();
    }

    /** Under-detecting is visible on a screen; mis-detecting is not. */
    @Test
    void shouldFindNothingWhenTheOwnerRegisteredNoAccounts() {
        assertThat(OwnedAccounts.none().contains("PL61109010140000071219812874")).isFalse();
        assertThat(OwnedAccounts.none().isEmpty()).isTrue();
        assertThat(OwnedAccounts.of(null).isEmpty()).isTrue();
        assertThat(OwnedAccounts.of(List.of()).isEmpty()).isTrue();
    }

    @Test
    void shouldIgnoreBlanksRatherThanStoreThem() {
        OwnedAccounts withBlanks = OwnedAccounts.of(
                java.util.Arrays.asList("PL61109010140000071219812874", "  ", null));

        assertThat(withBlanks.size()).isEqualTo(1);
        assertThat(withBlanks.contains("  ")).isFalse();
        assertThat(withBlanks.contains((String) null)).isFalse();
        assertThat(withBlanks.contains((BankAccountId) null)).isFalse();
    }

    @Test
    void shouldHoldEveryAccountTheOwnerRegistered() {
        OwnedAccounts three = OwnedAccounts.of(List.of(
                "PL61109010140000071219812874",
                "PL93187010452083105656550001",
                "DE89370400440532013000"));

        assertThat(three.size()).isEqualTo(3);
        assertThat(three.contains("DE89370400440532013000")).isTrue();
    }
}
