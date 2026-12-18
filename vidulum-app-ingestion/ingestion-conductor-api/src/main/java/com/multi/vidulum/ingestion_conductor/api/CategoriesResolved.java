package com.multi.vidulum.ingestion_conductor.api;

import com.multi.vidulum.ingestion_conductor.api.value.CategoryPlan;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_canonical.GroupKey;

import java.util.List;
import java.util.Map;

/**
 * What the ladder settled, what it did not, and which categories would have to exist.
 *
 * <p>Produced twice per session: pass one uses only the free priorities, pass two adds the model's
 * suggestions - and pass two is only asked for the groups pass one left {@link #open()}.
 */
public record CategoriesResolved(
        Map<GroupKey, Resolution> resolved,
        List<GroupSummary> open,
        CategoryPlan plan) implements StepOutcome {

    public CategoriesResolved {
        resolved = resolved == null ? Map.of() : Map.copyOf(resolved);
        open = open == null ? List.of() : List.copyOf(open);
        plan = plan == null ? CategoryPlan.empty() : plan;
    }

    public boolean everythingSettled() {
        return open.isEmpty();
    }
}
