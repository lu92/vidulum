package com.multi.vidulum.ingestion_conductor.api.value;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;

/**
 * One thing the owner could do with a group - and the same shape whoever proposed it.
 *
 * <p>One structure for a model's suggestion, a remembered pattern and a person's own choice. The
 * module this replaces has two vocabularies for the one decision, which is why its UI needs three
 * screens and the owner has to know which of them applies.
 */
public record Option(
        MappingAction action,
        CategoryName category,
        CategoryName parent,
        Type type,
        int confidence,
        ResolutionSource source,
        String reason) {
}
