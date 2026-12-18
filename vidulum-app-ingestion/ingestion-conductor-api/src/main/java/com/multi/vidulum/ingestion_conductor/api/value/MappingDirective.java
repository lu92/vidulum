package com.multi.vidulum.ingestion_conductor.api.value;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.ingestion_canonical.GroupKey;

/**
 * What a person told us to remember.
 *
 * @param remember defaults to true at the point of decision: the second statement from the same bank
 *                 asking nothing is the single largest saving after grouping, and it only works if
 *                 the answer becomes both a mapping and a pattern
 */
public record MappingDirective(
        GroupKey key,
        String bankCategory,
        String pattern,
        CategoryName category,
        CategoryName parent,
        Type type,
        int confidence,
        boolean remember) {
}
