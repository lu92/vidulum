package com.multi.vidulum.ingestion_staging.api;

import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;

import java.util.List;

/**
 * One stored row: what the bank said, and everything since decided about it.
 *
 * <p>A view, not the entity. Nothing outside {@code ingestion-staging} knows
 * {@code IngestionRowEntity} exists - no Mongo type reaches this contract, which is the one property
 * that lets the storage shape change without a consumer noticing.
 *
 * @param lineNo the line in the CSV, carried so a rejection can say which line - the thing an owner
 *               can actually act on
 * @param duplicateOfCashChangeId the id of the cash change this row collides with - the
 *                                <b>existing</b> one, not this row's own. The module this replaces
 *                                recorded the incoming id there, which told the owner nothing
 * @param resolution null until APPLY_RESOLUTION has written the group's decision onto the row
 * @param cashChangeId null until MARK_IMPORTED; what compensation reads to undo the import
 */
public record StagedRowView(
        String rowId,
        int lineNo,
        CanonicalRow original,
        ValidationStatus status,
        List<String> errors,
        String duplicateOfCashChangeId,
        boolean selfTransfer,
        GroupKey groupKey,
        Resolution resolution,
        String cashChangeId,
        String importError) {

    public StagedRowView {
        errors = errors == null ? List.of() : List.copyOf(errors);
    }

    public boolean isResolved() {
        return resolution != null;
    }

    public boolean isImported() {
        return cashChangeId != null;
    }

    /** Whether the owner should look at this row's category after the import. */
    public boolean isProvisional() {
        return resolution != null && resolution.provisional();
    }
}
