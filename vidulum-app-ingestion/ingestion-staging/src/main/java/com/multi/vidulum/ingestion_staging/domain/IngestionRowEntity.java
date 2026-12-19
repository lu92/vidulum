package com.multi.vidulum.ingestion_staging.domain;

import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_staging.api.StagedRowView;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.List;

/**
 * One row of one statement, and everything since decided about it.
 *
 * <h2>A document per row, not an array in the session</h2>
 *
 * <p>402 rows embedded in the session plus their decision history is a document that grows without
 * bound - and <b>MongoDB gives no uniqueness inside one document's array</b>, which is the lesson
 * {@code CashFlow.findImported} already taught this codebase: a multikey unique index permits repeats
 * within a single document. One document per row is what makes
 * {@code (cashFlowId, original.bankTransactionId)} a real index rather than decoration.
 *
 * <h2>The canonical row is stored as itself</h2>
 *
 * <p>Not copied field by field into an {@code OriginalDocument}. A second, hand-written copy of that
 * mapping is exactly how {@code bankTransactionId} once came back null from storage while the other
 * mapping path was complete - the defect CLAUDE.md records as "one mapping path per field, or the
 * field will exist in only one of them". Seventeen fields, one path.
 *
 * <h2>The rows expire and the session does not</h2>
 *
 * <p>{@link #expiresAt} carries a TTL index. That is the inverse of the arrangement being replaced,
 * where the session expires after 24 hours and the import job has no TTL at all - so the data outlived
 * the record of what had been done with it. Here the data goes and the process record stays.
 */
@Document("ingestion_rows")
@CompoundIndex(name = "session_status_idx", def = "{'sessionId': 1, 'status': 1}")
@CompoundIndex(name = "cf_bank_txn_idx", def = "{'cashFlowId': 1, 'original.bankTransactionId': 1}")
@Getter
@Builder(toBuilder = true)
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PUBLIC)
public class IngestionRowEntity {

    @Id
    private String rowId;

    @Indexed
    private String sessionId;

    @Indexed
    private String cashFlowId;

    /** The line in the CSV, so a rejection can name something a person can act on. */
    private int lineNo;

    /** The seventeen columns, as themselves. */
    private CanonicalRow original;

    // ——— what validation concluded (written by M3)
    private ValidationStatus status;
    @Builder.Default
    private List<String> errors = List.of();
    /** The <b>existing</b> cash change this row collides with - not this row's own id. */
    private String duplicateOfCashChangeId;
    private boolean selfTransfer;

    /** Assigned during VALIDATE; what ties this row to the group every decision is about. */
    @Indexed
    private String groupKey;

    /** Null until APPLY_RESOLUTION writes the group's decision onto the row. */
    private Resolution resolution;

    // ——— what the import made of it (written by MARK_IMPORTED)
    private String cashChangeId;
    private String importError;

    private Instant createdAt;

    /** TTL. The data goes; the session's record of what happened to it stays. */
    @Indexed(expireAfter = "0s")
    private Instant expiresAt;

    /**
     * The view this row is seen as from outside.
     *
     * <p><b>The only place the entity becomes the contract's type</b>, so there is one mapping path
     * rather than two that can disagree.
     */
    public StagedRowView toView() {
        return new StagedRowView(rowId, lineNo, original, status, errors, duplicateOfCashChangeId,
                selfTransfer, groupKey == null ? null
                : new com.multi.vidulum.ingestion_canonical.GroupKey(groupKey),
                resolution, cashChangeId, importError);
    }

    public boolean isResolved() {
        return resolution != null;
    }

    public boolean isImported() {
        return cashChangeId != null;
    }
}
