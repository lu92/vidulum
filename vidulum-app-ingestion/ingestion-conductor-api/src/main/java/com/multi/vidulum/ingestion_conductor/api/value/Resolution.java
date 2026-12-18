package com.multi.vidulum.ingestion_conductor.api.value;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;

/**
 * What a group was resolved to, and on whose authority.
 *
 * @param provisional whether this is a guess the owner should review after the import. Only
 *                    {@link ResolutionSource#FALLBACK} is provisional by definition; it is what makes
 *                    "import now, correct later" an honest offer rather than a silent downgrade.
 */
public record Resolution(
        CategoryName category,
        CategoryName parent,
        Type type,
        ResolutionSource source,
        int confidence,
        boolean provisional,
        String reason) {
}
