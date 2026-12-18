package com.multi.vidulum.ingestion_conductor.api.value;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.ingestion_canonical.GroupKey;

/** What the model thinks a group is, keyed back to the group it was asked about. */
public record Suggestion(
        GroupKey key,
        CategoryName category,
        CategoryName parent,
        Type type,
        int confidence,
        String reason) {
}
