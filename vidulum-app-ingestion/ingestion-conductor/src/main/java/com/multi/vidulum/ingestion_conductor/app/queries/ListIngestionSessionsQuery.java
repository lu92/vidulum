package com.multi.vidulum.ingestion_conductor.app.queries;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.shared.cqrs.queries.Query;

/** Every session of one cash flow, newest first - the history list behind the upload screen. */
public record ListIngestionSessionsQuery(CashFlowId cashFlowId, UserId askedBy) implements Query {
}
