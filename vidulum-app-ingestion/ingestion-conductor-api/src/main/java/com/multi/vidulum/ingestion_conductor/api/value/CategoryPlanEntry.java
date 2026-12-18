package com.multi.vidulum.ingestion_conductor.api.value;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;

/** One category to create. {@code parent} null means top-level. */
public record CategoryPlanEntry(CategoryName name, CategoryName parent, Type type) {

    /** Derived, not data - see {@code CanonicalRow.isAutoCategorizeable()} for why this matters. */
    @JsonIgnore
    public boolean isRoot() {
        return parent == null || CategoryName.NOT_DEFINED.equals(parent);
    }
}
