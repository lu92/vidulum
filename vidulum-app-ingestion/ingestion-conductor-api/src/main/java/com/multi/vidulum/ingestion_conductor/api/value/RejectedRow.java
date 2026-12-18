package com.multi.vidulum.ingestion_conductor.api.value;

import com.multi.vidulum.common.error.ErrorCode;

/**
 * A row that will not be imported, and why - per row, with a line number.
 *
 * <p>This is what the owner gets instead of a session status saying {@code HAS_VALIDATION_ERRORS} and
 * nothing else. A rejected row is information, not a failure: the import carries on without it.
 */
public record RejectedRow(String rowId, int lineNo, ErrorCode code, String message) {
}
