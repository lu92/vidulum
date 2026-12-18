package com.multi.vidulum.ingestion_intake;

import com.multi.vidulum.ingestion_canonical.CanonicalRow;

import java.util.List;

/**
 * What a file turned into: the rows that read, the ones that did not, and how many there were.
 *
 * <p>The parser reports; the saga decides. Whether 6 rejected rows out of 402 should stop the import
 * is a policy question, and it is answered in the conductor - here both halves simply travel together.
 *
 * @param totalRows data rows seen, which is always {@code rows.size() + errors.size()}
 */
public record ParseResult(List<CanonicalRow> rows, List<ParseError> errors, int totalRows) {

    public ParseResult {
        rows = rows == null ? List.of() : List.copyOf(rows);
        errors = errors == null ? List.of() : List.copyOf(errors);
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
