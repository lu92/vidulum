package com.multi.vidulum.ingestion_conductor.api;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.ingestion_conductor.api.value.TypedCategory;

import java.util.List;

/**
 * Which categories this session created and which were already there.
 *
 * <p><b>{@link #created()} is what compensation deletes</b>, and the distinction is the point: a
 * category that already existed is not ours to remove, and neither is one the owner has since used
 * for something else.
 */
public record CategoriesProvisioned(List<TypedCategory> created, List<TypedCategory> existed)
        implements StepOutcome {

    public CategoriesProvisioned {
        created = created == null ? List.of() : List.copyOf(created);
        existed = existed == null ? List.of() : List.copyOf(existed);
    }

    public static CategoriesProvisioned nothingToDo() {
        return new CategoriesProvisioned(List.of(), List.of());
    }

    public CategoriesProvisioned withCreated(CategoryName name, Type type) {
        List<TypedCategory> grown = new java.util.ArrayList<>(created);
        grown.add(new TypedCategory(name, type));
        return new CategoriesProvisioned(grown, existed);
    }
}
