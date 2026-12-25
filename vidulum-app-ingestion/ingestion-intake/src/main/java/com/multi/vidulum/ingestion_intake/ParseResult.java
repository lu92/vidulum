package com.multi.vidulum.ingestion_intake;

import com.multi.vidulum.ingestion_canonical.CanonicalRow;

import java.util.List;

/**
 * What a file turned into: the rows that read, the ones that did not, and how many there were.
 *
 * <p>The parser reports; the saga decides. Whether 6 rejected rows out of 402 should stop the import
 * is a policy question, and it is answered in the conductor - here both halves simply travel together.
 *
 */
public record ParseResult(List<CanonicalRow> rows, List<ParseError> errors) {

    /**
     * Null-guards and copies both lists, and <b>nothing else</b>.
     *
     * <p>It is not where {@code totalRows} is set, because {@code totalRows} is not a field: see
     * {@link #totalRows()}. The copies are the whole job here - a caller that kept its own reference
     * to the list it passed in could otherwise change what this result says afterwards.
     */
    public ParseResult {
        rows = rows == null ? List.of() : List.copyOf(rows);
        errors = errors == null ? List.of() : List.copyOf(errors);
    }

    public static ParseResult empty() {
        return new ParseResult(List.of(), List.of());
    }

    /**
     * How many data rows the file had.
     *
     * <p><b>Derived rather than stored, and that is the correction.</b> It used to be a third
     * component the caller passed in as {@code rows.size() + errors.size()} - a number that has to
     * equal a computation is a number that can disagree with it, and the compact constructor did not
     * even normalise it. Every row either read or did not; there is no third outcome for it to count.
     */
    public int totalRows() {
        return rows.size() + errors.size();
    }

    public boolean isEmpty() {
        return rows.isEmpty();
    }

    public int successfulRows() {
        return rows.size();
    }

    public int failedRows() {
        return errors.size();
    }
}
