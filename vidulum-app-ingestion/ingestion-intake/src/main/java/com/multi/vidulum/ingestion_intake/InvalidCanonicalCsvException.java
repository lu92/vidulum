package com.multi.vidulum.ingestion_intake;

import com.multi.vidulum.common.error.BusinessException;
import com.multi.vidulum.common.error.ErrorCode;

/**
 * The file is not a canonical CSV at all - no header, a header that disagrees with
 * {@code CanonicalColumns.HEADERS}, or no bytes.
 *
 * <p><b>The only thing this module throws.</b> Everything about a single row is a position in
 * {@code ParseResult.errors()}: one broken line must not take the other 401 with it. That split is
 * the whole reason the parser reports instead of refusing.
 */
public class InvalidCanonicalCsvException extends BusinessException {

    public InvalidCanonicalCsvException(String message) {
        super(message);
    }

    public InvalidCanonicalCsvException(String message, Throwable cause) {
        super(message, cause);
    }

    @Override
    public ErrorCode getErrorCode() {
        return ErrorCode.INGESTION_INVALID_CSV;
    }
}
