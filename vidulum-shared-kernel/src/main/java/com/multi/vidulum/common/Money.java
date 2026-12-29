package com.multi.vidulum.common;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Money {
    @JsonFormat(shape = JsonFormat.Shape.NUMBER_FLOAT)
    private BigDecimal amount;
    private String currency;

    public static Money of(double amount, String currency) {
        return new Money(BigDecimal.valueOf(amount), currency);
    }

    public static Money of(BigDecimal amount, String currency) {
        return new Money(amount, currency);
    }

    public static Money zero(String currency) {
        return Money.of(BigDecimal.ZERO, currency);
    }

    public static Money one(String currency) {
        return Money.of(BigDecimal.ONE, currency);
    }

    public Money multiply(double quantity) {
        BigDecimal newAmount = amount.multiply(BigDecimal.valueOf(quantity));
        return new Money(newAmount, currency);
    }

    public Money multiply(Quantity quantity) {
        BigDecimal newAmount = amount.multiply(BigDecimal.valueOf(quantity.getQty()));
        return new Money(newAmount, currency);
    }

    public Money minus(Money other) {
        sameCurrencyAs(other, "subtract");
        return new Money(amount.subtract(other.amount), currency);
    }

    public double diffPct(Money other) {
        sameCurrencyAs(other, "compare");
        return amount.compareTo(other.amount) == 0 || amount.compareTo(BigDecimal.ZERO) == 0? 0 : amount.divide(other.amount, 8, RoundingMode.FLOOR).subtract(BigDecimal.ONE).doubleValue();
    }

    public Money plus(Money other) {
        sameCurrencyAs(other, "add");
        return new Money(amount.add(other.amount), currency);
    }

    public Money divide(double number) {
        return Money.of(amount.divide(BigDecimal.valueOf(number), RoundingMode.CEILING), currency);
    }

    public Money divide(Quantity quantity) {
        return Money.of(amount.divide(BigDecimal.valueOf(quantity.getQty()), RoundingMode.CEILING), currency);
    }

    public Money divide(Money other) {
        sameCurrencyAs(other, "divide");
        return Money.of(amount.divide(other.getAmount(), RoundingMode.CEILING), currency);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Money money = (Money) o;
        return amount.compareTo(money.amount) == 0 && Objects.equals(currency, money.currency);
    }

    @Override
    public int hashCode() {
        return Objects.hash(amount.doubleValue(), currency);
    }

    public Money withScale(int scale) {
        return new Money(new BigDecimal(amount.toString()).setScale(scale, RoundingMode.HALF_UP), currency);
    }

    public Money abs() {
        return new Money(amount.abs(), currency);
    }

    @JsonIgnore
    public boolean isPositive() {
        return amount.compareTo(BigDecimal.ZERO) > 0;
    }

    @JsonIgnore
    public boolean isNegative() {
        return amount.compareTo(BigDecimal.ZERO) < 0;
    }

    /**
     * Refuses arithmetic between two different currencies.
     *
     * <p><b>What this replaces was silent and wrong.</b> {@code plus} took the amount from the right
     * operand and the currency from the left, with no check at all - so a cash flow in PLN absorbed
     * 22.14 EUR as 22.14 PLN. It is not an ingestion problem: {@code plus} and {@code minus} compute cash
     * flow balances, portfolio valuations and pnl, so every mixing of currencies anywhere was a silent
     * arithmetic error rather than a visible failure.
     *
     * <p><b>An {@link IllegalArgumentException}, deliberately, and not a {@code BusinessException} with
     * an {@code ErrorCode}.</b> A statement row in a foreign currency is a business failure and is
     * answered as one, upstream, by the validation task M7. Reaching this method with two currencies
     * means that guard was missing - which is a defect in our code, not something the owner did, and
     * answering it with a 4xx would tell them to fix something they have no part in. It is also why
     * nothing should catch it.
     *
     * <p>{@code null} currencies are let through: {@code Money} does not enforce one at construction,
     * and refusing here would turn an old document into an outage rather than reporting the one thing
     * this method knows about.
     */
    private void sameCurrencyAs(Money other, String operation) {
        if (currency == null || other == null || other.currency == null) {
            return;
        }
        if (!currency.equalsIgnoreCase(other.currency)) {
            throw new IllegalArgumentException("cannot " + operation + " " + other.amount + " "
                    + other.currency + " and " + amount + " " + currency
                    + " - these are different currencies and converting between them is not Money's job");
        }
    }

}
