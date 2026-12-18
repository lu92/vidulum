package com.multi.vidulum.ingestion_staging.api;

import java.util.List;

/**
 * A page of rows.
 *
 * <p>Paged because 402 rows is the smallest real statement seen, not the largest - the second one
 * measured has 791, and the multipart limit allows about 25 000.
 */
public record RowPage(List<StagedRowView> rows, int page, int size, long total) {

    public RowPage {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    public static RowPage empty(int page, int size) {
        return new RowPage(List.of(), page, size, 0L);
    }

    public boolean hasMore() {
        return (long) (page + 1) * size < total;
    }
}
