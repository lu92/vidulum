package com.multi.vidulum.ingestion_staging.api;

import java.util.EnumSet;
import java.util.Set;

/**
 * Which rows a caller wants.
 *
 * <p>{@code null} on {@code resolved} and {@code imported} means "either" rather than "false" - three
 * answers, not two, because "every row" and "every unresolved row" are different questions and a
 * boolean cannot hold both.
 */
public record RowFilter(Set<ValidationStatus> statuses, Boolean resolved, Boolean imported) {

    public RowFilter {
        statuses = statuses == null || statuses.isEmpty()
                ? EnumSet.allOf(ValidationStatus.class)
                : Set.copyOf(statuses);
    }

    /** What the import reads: the rows that will actually become cash changes. */
    public static RowFilter valid() {
        return new RowFilter(EnumSet.of(ValidationStatus.VALID), null, null);
    }

    public static RowFilter all() {
        return new RowFilter(EnumSet.allOf(ValidationStatus.class), null, null);
    }

    /** What the failure screen reads. */
    public static RowFilter rejected() {
        return new RowFilter(EnumSet.of(ValidationStatus.REJECTED), null, null);
    }

    /** What "15 rows were already there" reads. */
    public static RowFilter duplicates() {
        return new RowFilter(EnumSet.of(ValidationStatus.DUPLICATE), null, null);
    }

    /**
     * Valid rows that reached the cash flow.
     *
     * <p>Named {@code importedOnly} rather than {@code imported} only because a record cannot have a
     * static method with the same name as a component.
     *
     * <p><b>This is not the review-later list, and the contract cannot express that one yet.</b> That
     * list is "imported <i>and</i> provisional", and provisional is a property of the resolution
     * rather than of these three fields - so it can be read off {@link StagedRowView#isProvisional()}
     * per row but not paged. The screen that needs it is U5; whether this filter grows a fourth field
     * or the conductor asks a different question is that task's to settle.
     */
    public static RowFilter importedOnly() {
        return new RowFilter(EnumSet.of(ValidationStatus.VALID), null, true);
    }

    public boolean accepts(StagedRowView row) {
        if (!statuses.contains(row.status())) {
            return false;
        }
        if (resolved != null && resolved != row.isResolved()) {
            return false;
        }
        return imported == null || imported == row.isImported();
    }
}
