package com.multi.vidulum.ingestion_intake;

import com.multi.vidulum.common.error.ErrorCode;

/**
 * Why one row could not be read.
 *
 * @param lineNo  the line in the file as a text editor counts it - the header is line 1, so the
 *                first data row is line 2. The number a person can act on.
 * @param column  which column was at fault, by its canonical name; null when the row as a whole was
 * @param message what to tell the owner
 * @param code    so the conductor and the UI can treat it like any other business failure
 */
public record ParseError(int lineNo, String column, String message, ErrorCode code) {
}
