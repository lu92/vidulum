package com.multi.vidulum.ingestion_staging.policy;

import com.multi.vidulum.ingestion_canonical.CanonicalRow;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Whose account a statement is about, decided once for the whole file.
 *
 * <p><b>By majority, not by agreement.</b> Measured on the two fixtures: Nest names one account on all
 * 402 rows, but Pekao names its main account on <b>784 of 791</b> and three other spellings on the
 * remaining seven - a second account of the owner's, and one written as a bare NRB. A rule requiring
 * every row to match would refuse a real statement; a rule looking at the first row would hand the
 * verdict to whichever end the bank exported from.
 *
 * <p><b>Silence is not a mismatch.</b> A statement whose account columns are all empty says nothing
 * about whose it is, and refusing it would be inventing evidence. Some banks do not export the column
 * at all, so {@link #of} answers empty and the caller lets the import through - the balance attestation
 * is still there as the slower check.
 *
 * <p>Why a whole-session question and not a per-row one: the owner's account appears in every row, so
 * asking it 402 times would answer the same thing 402 times, and a row is not individually wrong for
 * having come from another account - the <b>file</b> is.
 *
 * @see <a href="file:../../../../../../../../../docs/features-backlog/ingestion-conductor-design/11-znaleziska-z-danych.md">specification 11</a>
 */
public record StatementAccount(String number, int rowsNaming, int rowsTotal) {

    /**
     * The account the most rows name, or empty when no row names one.
     *
     * @param rows the parsed statement, in any order
     */
    public static Optional<StatementAccount> of(List<CanonicalRow> rows) {
        Map<String, Integer> counted = new LinkedHashMap<>();
        for (CanonicalRow row : rows) {
            String account = row.ownerAccount();
            if (account != null && !account.isBlank()) {
                counted.merge(account.trim(), 1, Integer::sum);
            }
        }
        return counted.entrySet().stream()
                // Highest count wins; ties go to the first seen, which keeps the answer stable for a
                // given file rather than depending on map iteration.
                .max(Map.Entry.comparingByValue())
                .map(winner -> new StatementAccount(winner.getKey(), winner.getValue(), rows.size()));
    }

    /** How the refusal should read - both numbers, because only the owner can tell which is wrong. */
    public String mismatchAgainst(String cashFlowAccount) {
        return "this statement is for account " + number + " (named by " + rowsNaming + " of "
                + rowsTotal + " rows) but this cash flow is for " + cashFlowAccount;
    }
}
