package com.multi.vidulum.ingestion_staging.app;

import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_staging.api.IngestionRowsApi;
import com.multi.vidulum.ingestion_staging.api.RowCounts;
import com.multi.vidulum.ingestion_staging.api.RowFilter;
import com.multi.vidulum.ingestion_staging.api.RowPage;
import com.multi.vidulum.ingestion_staging.api.StagedRowView;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;
import com.multi.vidulum.ingestion_staging.domain.DomainIngestionRowRepository;
import com.multi.vidulum.ingestion_staging.domain.IngestionRowEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Answers the read-only contract.
 *
 * <p>Reading only, because there is no writing method to implement: the contract has none, and that
 * absence is what keeps the one allowed edge between workers from growing into writing somebody else's
 * collection. Writing happens through {@code DomainIngestionRowRepository}, which only this module has,
 * and only in answer to a saga instruction.
 */
@Component
@RequiredArgsConstructor
public class IngestionRowsApiImpl implements IngestionRowsApi {

    private final DomainIngestionRowRepository repository;

    /**
     * One page of a session's rows.
     *
     * <p><b>The status filter goes to the database and the two flags are applied after.</b> Not an
     * oversight: {@code resolved} and {@code imported} are "either" by default, so in the common case
     * there is nothing to apply, and when there is, the alternative is a query per combination. The
     * paging stays honest because the status filter - the one that actually narrows 402 rows to 381 -
     * is the one the index serves.
     */
    @Override
    public RowPage rowsOf(SessionId sessionId, RowFilter filter, int page, int size) {
        RowFilter effective = filter == null ? RowFilter.all() : filter;
        List<ValidationStatus> statuses = List.copyOf(effective.statuses());

        List<StagedRowView> rows = repository.findBySession(sessionId, statuses, page, size).stream()
                .map(IngestionRowEntity::toView)
                .filter(effective::accepts)
                .toList();

        return new RowPage(rows, page, size, repository.countBySession(sessionId, statuses));
    }

    /**
     * The counters, without fetching a row for the caller.
     *
     * <p>Counted from the session's rows in one read rather than seven {@code count} queries, because
     * the counters are always wanted together - this is what the conductor rebuilds its picture from
     * after a recovery.
     */
    @Override
    public RowCounts countsOf(SessionId sessionId) {
        List<IngestionRowEntity> rows = repository.findAllBySession(sessionId);
        int total = rows.size();
        int valid = 0;
        int duplicate = 0;
        int rejected = 0;
        int resolved = 0;
        int imported = 0;
        int failedToImport = 0;

        for (IngestionRowEntity row : rows) {
            switch (row.getStatus() == null ? ValidationStatus.VALID : row.getStatus()) {
                case VALID -> valid++;
                case DUPLICATE -> duplicate++;
                case REJECTED -> rejected++;
            }
            if (row.isResolved()) {
                resolved++;
            }
            if (row.isImported()) {
                imported++;
            }
            if (row.getImportError() != null) {
                failedToImport++;
            }
        }
        return new RowCounts(total, valid, duplicate, rejected, resolved, imported, failedToImport);
    }

    @Override
    public RowPage rowsOfGroup(SessionId sessionId, GroupKey groupKey, int page, int size) {
        List<StagedRowView> rows = repository.findByGroup(sessionId, groupKey.value(), page, size)
                .stream()
                .map(IngestionRowEntity::toView)
                .toList();

        return new RowPage(rows, page, size, repository.countByGroup(sessionId, groupKey.value()));
    }
}
