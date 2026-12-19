package com.multi.vidulum.ingestion_conductor.domain;

import com.multi.vidulum.common.error.BusinessException;
import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_conductor.api.SessionId;

/**
 * No such session - <b>or one that belongs to somebody else</b>.
 *
 * <p>The second case answers 404 rather than 403 on purpose, and it is the same convention
 * {@code /exchange-connection} follows: a 403 confirms that the resource exists, which is an answer
 * nobody asking about another person's session is entitled to. One exception for both cases is what
 * keeps a caller from telling them apart by the status code.
 */
public class IngestionSessionNotFoundException extends BusinessException {

    public IngestionSessionNotFoundException(SessionId sessionId) {
        super("ingestion session " + sessionId.value() + " not found");
    }

    @Override
    public ErrorCode getErrorCode() {
        return ErrorCode.INGESTION_SESSION_NOT_FOUND;
    }
}
