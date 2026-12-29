package com.multi.vidulum.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Task K15: arithmetic between two currencies is refused instead of quietly producing a wrong number.
 *
 * <p>What it replaces: {@code plus} took the amount from the right operand and the currency from the
 * left, with no check, so {@code 100 PLN .plus(22.14 EUR)} answered <b>122.14 PLN</b>. Nothing threw,
 * nothing logged, and the number flowed on into a balance, a valuation or a pnl figure.
 */
@DisplayName("K15: Money refuses arithmetic across currencies")
class MoneyCurrencyGuardTest {

    private static final Money HUNDRED_PLN = Money.of(new BigDecimal("100.00"), "PLN");
    private static final Money SOME_EUR = Money.of(new BigDecimal("22.14"), "EUR");

    @Test
    @DisplayName("Adding a foreign amount throws instead of answering 122.14 PLN")
    void shouldRefuseToAddADifferentCurrency() {
        assertThatThrownBy(() -> HUNDRED_PLN.plus(SOME_EUR))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("EUR")
                .hasMessageContaining("PLN")
                .as("both amounts, so a log line identifies which call site did it")
                .hasMessageContaining("22.14")
                .hasMessageContaining("100.00");
    }

    @Test
    @DisplayName("And so does subtracting, dividing and comparing one")
    void shouldRefuseEveryArithmeticPairingOfTwoCurrencies() {
        // All four share the defect: each takes the other operand's amount and keeps its own currency,
        // and for divide and diffPct the answer is a ratio whose currency never meant anything anyway.
        assertThatThrownBy(() -> HUNDRED_PLN.minus(SOME_EUR)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HUNDRED_PLN.divide(SOME_EUR)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HUNDRED_PLN.diffPct(SOME_EUR)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("The same currency in a different case is the same currency")
    void shouldNotRefuseTheSameCurrencySpelledDifferently() {
        assertThatCode(() -> HUNDRED_PLN.plus(Money.of(new BigDecimal("1.00"), "pln")))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Arithmetic in one currency is untouched")
    void shouldStillAddWithinOneCurrency() {
        assertThat(HUNDRED_PLN.plus(Money.of(new BigDecimal("22.14"), "PLN")))
                .isEqualTo(Money.of(new BigDecimal("122.14"), "PLN"));
    }

    /**
     * A {@code Money} with no currency is let through rather than refused.
     *
     * <p>{@code Money} does not require a currency at construction, so documents written before anything
     * did can still be read. Refusing here would turn one such value into an outage, which is the
     * failure mode this codebase has already paid for once - a stored IBAN re-validated on every read
     * made a whole profile unreadable.
     */
    @Test
    @DisplayName("A currency-less amount is not refused - that is a different problem")
    void shouldNotRefuseWhenEitherSideHasNoCurrency() {
        Money noCurrency = Money.of(new BigDecimal("5.00"), null);

        assertThatCode(() -> HUNDRED_PLN.plus(noCurrency)).doesNotThrowAnyException();
        assertThatCode(() -> noCurrency.plus(HUNDRED_PLN)).doesNotThrowAnyException();
    }
}
