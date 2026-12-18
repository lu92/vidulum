package com.multi.vidulum.ingestion_conductor.app.commands.start_ingestion;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.error.BusinessException;
import com.multi.vidulum.common.error.ErrorCode;

/**
 * Another ingestion of this cash flow has not finished.
 *
 * <p>A guard rather than a limitation, and it exists because of a gap elsewhere: without
 * {@code deleteImported} on the cash flow contract (task X2), compensation can only undo
 * <i>everything</i> a cash flow has imported - so two overlapping sessions would make undoing one an
 * undoing of both.
 *
 * <p><b>The UI renders this as a link to the running session, not as an error</b> (specification 12):
 * the owner almost always wants to go and look at it.
 */
public class IngestionAlreadyActiveException extends BusinessException {

    private final String activeSessionId;

    public IngestionAlreadyActiveException(CashFlowId cashFlowId, String activeSessionId) {
        super("ingestion session " + activeSessionId + " for cash flow " + cashFlowId.id()
                + " has not finished yet");
        this.activeSessionId = activeSessionId;
    }

    /** So the screen can link to it instead of only naming it. */
    public String activeSessionId() {
        return activeSessionId;
    }

    @Override
    public ErrorCode getErrorCode() {
        return ErrorCode.INGESTION_SESSION_ALREADY_ACTIVE;
    }
}
