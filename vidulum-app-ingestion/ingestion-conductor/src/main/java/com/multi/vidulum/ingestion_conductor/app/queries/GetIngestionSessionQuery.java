package com.multi.vidulum.ingestion_conductor.app.queries;

import com.multi.vidulum.common.UserId;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.shared.cqrs.queries.Query;

/**
 * One session, in full.
 *
 * <p>Carries the asking user because ownership is part of the question, not a check performed
 * afterwards - a handler that returned the session and left the controller to compare owners would be
 * one forgotten comparison away from leaking somebody's statement.
 */
public record GetIngestionSessionQuery(SessionId sessionId, UserId askedBy) implements Query {
}
