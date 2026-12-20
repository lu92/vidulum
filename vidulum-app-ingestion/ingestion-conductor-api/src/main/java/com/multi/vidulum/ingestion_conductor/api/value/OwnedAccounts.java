package com.multi.vidulum.ingestion_conductor.api.value;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.multi.vidulum.common.BankAccountId;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The accounts the owner has told us are theirs.
 *
 * <p><b>What this is, in business terms:</b> a transfer whose counterparty is one of these is the owner
 * moving their own money - real movement, but neither income nor spending. It is the input to
 * self-transfer detection, and it is the reason a statement full of transfers between one person's own
 * accounts does not read as a month of enormous expenses.
 *
 * <p>{@link BankAccountId} rather than {@code String}, because that type exists for exactly this: its
 * own documentation names self-transfer detection as its purpose, it normalises whitespace and case,
 * and it deliberately does not validate IBANs - so a number stored years ago cannot become unreadable
 * because a validator grew stricter. Not {@code OwnedAccountNumber} either: that is
 * {@code user_financial_profile}'s type for its own door and carries a currency this has no use for.
 *
 * <p><b>The matching rule lives here, not in the worker that asks the question.</b> It used to be
 * fifteen lines of string handling inside the row validator; a rule about what counts as "the same
 * account" belongs with the accounts.
 */
public record OwnedAccounts(Set<BankAccountId> accounts) {

    public OwnedAccounts {
        accounts = accounts == null ? Set.of() : Set.copyOf(accounts);
    }

    /** The owner has told us about no accounts - self-transfers then go undetected, see {@link #contains}. */
    public static OwnedAccounts none() {
        return new OwnedAccounts(Set.of());
    }

    /** From whatever the profile answered with - order kept so a log reads the way the owner listed them. */
    public static OwnedAccounts of(List<String> rawAccountNumbers) {
        if (rawAccountNumbers == null || rawAccountNumbers.isEmpty()) {
            return none();
        }
        Set<BankAccountId> accounts = new LinkedHashSet<>();
        rawAccountNumbers.stream()
                .filter(raw -> raw != null && !raw.isBlank())
                .map(BankAccountId::new)
                .forEach(accounts::add);
        return new OwnedAccounts(accounts);
    }

    /**
     * Whether {@code candidate} is one of these accounts.
     *
     * <p><b>One account is written three ways across the two measured statements</b>, and all three are
     * it:
     *
     * <pre>
     * 93187010452083105656550001    26 digits  - a Polish NRB, as the bank's own header writes it
     * '98124014441111001078171074  26 digits  - the same shape, quoted by a spreadsheet export
     * PL61109010140000071219812874  28 chars   - an IBAN, as an owner types it
     * </pre>
     *
     * So anything that is not a letter or a digit goes first, and <b>when exactly one side carries a
     * country prefix it is dropped before comparing</b>. When both carry one they are compared in full,
     * so two different countries never collide because their national numbers match.
     *
     * <p>The same shape of rule as {@code CashFlowSkeletonView.isSameAccount}, and deliberately a
     * second copy of it: that one decides whether a statement is about <i>the cash flow's</i> account,
     * this one whether a counterparty is <i>the owner's</i>. Two locks on two doors.
     *
     * <p>Answers {@code false} for an empty set rather than throwing. An owner who has registered no
     * accounts gets no self-transfers detected, which <b>under-detects rather than mis-detects</b>: a
     * transfer between their own accounts is counted as spending, visibly wrong on a screen rather than
     * quietly wrong in a total.
     */
    public boolean contains(BankAccountId candidate) {
        if (candidate == null || accounts.isEmpty()) {
            return false;
        }
        String theirs = alphanumeric(candidate.value());
        if (theirs.isEmpty()) {
            return false;
        }
        return accounts.stream().anyMatch(owned -> sameAccount(alphanumeric(owned.value()), theirs));
    }

    /** {@link #contains} for a caller holding the number as the source system spelled it. */
    public boolean contains(String rawAccountNumber) {
        return rawAccountNumber != null && !rawAccountNumber.isBlank()
                && contains(new BankAccountId(rawAccountNumber));
    }

    /**
     * Derived, not data.
     *
     * <p>{@code @JsonIgnore} because Jackson reads an {@code isX()} method as a property: without it,
     * this value is written into every ValidateRowsCommand as {@code empty} and then refused on the way
     * back, since the canonical constructor has no such parameter. The protocol's round-trip test
     * caught it, as it did for three other accessors before this one.
     */
    @JsonIgnore
    public boolean isEmpty() {
        return accounts.isEmpty();
    }

    public int size() {
        return accounts.size();
    }

    private static boolean sameAccount(String mine, String theirs) {
        return hasCountryPrefix(mine) == hasCountryPrefix(theirs)
                ? mine.equals(theirs)
                : withoutCountryPrefix(mine).equals(withoutCountryPrefix(theirs));
    }

    private static String alphanumeric(String account) {
        return account == null ? "" : account.replaceAll("[^A-Za-z0-9]", "").toUpperCase();
    }

    private static boolean hasCountryPrefix(String account) {
        return account.length() > 2
                && Character.isLetter(account.charAt(0))
                && Character.isLetter(account.charAt(1));
    }

    private static String withoutCountryPrefix(String account) {
        return hasCountryPrefix(account) ? account.substring(2) : account;
    }
}
