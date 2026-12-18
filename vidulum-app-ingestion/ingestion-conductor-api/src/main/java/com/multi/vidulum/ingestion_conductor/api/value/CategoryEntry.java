package com.multi.vidulum.ingestion_conductor.api.value;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;

/**
 * A category in the cash flow: its name, its side, and its parent.
 *
 * <p>{@code parent} null means top-level - the encoding {@code CategoryNodeView.isRoot()} already
 * uses, so the two halves of the contract agree.
 */
public record CategoryEntry(CategoryName name, CategoryName parent, Type type) {

    public TypedCategory typed() {
        return new TypedCategory(name, type);
    }
}
