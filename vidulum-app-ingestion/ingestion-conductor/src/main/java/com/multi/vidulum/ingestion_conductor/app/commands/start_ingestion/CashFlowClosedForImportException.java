package com.multi.vidulum.ingestion_conductor.app.commands.start_ingestion;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.error.BusinessException;
import com.multi.vidulum.common.error.ErrorCode;

/** A closed cash flow accepts nothing more. */
public class CashFlowClosedForImportException extends BusinessException {

    public CashFlowClosedForImportException(CashFlowId cashFlowId) {
        super("cash flow " + cashFlowId.id() + " is closed and accepts no imports");
    }

    @Override
    public ErrorCode getErrorCode() {
        return ErrorCode.CASHFLOW_CLOSED;
    }
}
