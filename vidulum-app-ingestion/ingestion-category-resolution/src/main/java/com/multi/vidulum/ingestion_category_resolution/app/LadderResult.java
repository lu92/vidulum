package com.multi.vidulum.ingestion_category_resolution.app;

import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.value.CategoryPlan;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.Option;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;

import java.util.List;
import java.util.Map;

/**
 * What the ladder decided, and what it could not.
 *
 * <p><b>Module-local on purpose, unlike {@code CategoriesResolved}.</b> The step reply carries
 * {@code List<GroupSummary>} for the open groups; this carries {@link OpenGroup}, which adds the options
 * and the recommendation the decision screen needs. Widening the reply is {@code R5}/{@code S9} work -
 * doing it here would change what the saga and {@code MaterialityFilter} receive for the sake of data
 * nothing reads yet.
 *
 * @param resolved one entry per group the ladder settled, with the rung that settled it
 * @param open     groups left for the owner or the model, each already carrying what it could offer
 * @param plan     the categories that must exist in the cash flow before any of this can be imported
 */
public record LadderResult(Map<GroupKey, Resolution> resolved,
                           List<OpenGroup> open,
                           CategoryPlan plan) {

    public LadderResult {
        resolved = resolved == null ? Map.of() : Map.copyOf(resolved);
        open = open == null ? List.of() : List.copyOf(open);
        plan = plan == null ? CategoryPlan.empty() : plan;
    }

    /** The open groups as the step reply still wants them, until R5 widens it. */
    public List<GroupSummary> openSummaries() {
        return open.stream().map(OpenGroup::group).toList();
    }

    /**
     * One group nobody could settle, with what was on offer.
     *
     * @param options     candidates worth showing, strongest first; empty when nothing reached the floor
     * @param recommended which of them to pre-select, or {@code null} when the honest answer is none
     * @param reason      why it is open, in words the screen can show - {@code LOW_CONFIDENCE} and
     *                    {@code NO_CANDIDATE} are different situations and the owner can tell them apart
     */
    public record OpenGroup(GroupSummary group, List<Option> options, Option recommended, String reason) {

        public OpenGroup {
            options = options == null ? List.of() : List.copyOf(options);
        }
    }
}
