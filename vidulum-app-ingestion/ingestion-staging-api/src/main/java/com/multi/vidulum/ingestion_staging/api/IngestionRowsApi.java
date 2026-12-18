package com.multi.vidulum.ingestion_staging.api;

import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.shared.module.ModuleApi;

/**
 * What another module may ask about a session's rows. <b>Read-only, and that is the whole shape of
 * it.</b>
 *
 * <p>There is no saving method here, so the edge cannot grow into writing somebody else's collection.
 * That is not a promise in a comment - it is the absence of a method. Writing to
 * {@code ingestion_rows} happens in {@code ingestion-staging} alone, and only in answer to a saga
 * command.
 *
 * <p>Three readers, each for one reason:
 * <ul>
 *   <li>{@code ingestion-cashflow-writer} - the rows to import, and the pairs to mark afterwards.
 *   <li>{@code ingestion-classification} - the rows of the open groups, because the categorization
 *       contract takes transactions and groups them itself; sending synthetic representatives would
 *       make its grouping a no-op.
 *   <li>{@code ingestion-conductor} - the row preview under {@code GET /api/v2/ingestion/{id}/rows},
 *       and the counters after a recovery.
 * </ul>
 *
 * <p>The module it replaces has no such contract: {@code importing} reads
 * {@code StagingSessionMongoRepository} directly in eleven files and {@code classification} calls
 * lifecycle methods on another section's entity in six. Both of those are legal today because
 * everything lives in one jar.
 */
public interface IngestionRowsApi extends ModuleApi {

    /** One page of a session's rows. */
    RowPage rowsOf(SessionId sessionId, RowFilter filter, int page, int size);

    /** The counters alone - no rows fetched. */
    RowCounts countsOf(SessionId sessionId);

    /** The rows of one group, for "what is actually in this group". */
    RowPage rowsOfGroup(SessionId sessionId, GroupKey groupKey, int page, int size);
}
