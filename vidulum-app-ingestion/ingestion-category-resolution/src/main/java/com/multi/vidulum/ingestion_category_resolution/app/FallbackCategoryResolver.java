package com.multi.vidulum.ingestion_category_resolution.app;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.value.CategoryPlan;
import com.multi.vidulum.ingestion_conductor.api.value.CategorySnapshot;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Settles every group without asking anybody, using what the bank already said.
 *
 * <p><b>The two names it invents are English; the ones it borrows are whatever the bank wrote.</b>
 * A Polish statement yields Polish categories - "Przelewy wychodzące", "Opłaty i prowizje" - because
 * borrowing the bank's own word is the point of the fallback, and translating it would be inventing a
 * category the statement does not have. Only {@link #UNCATEGORIZED} and {@link #SELF_TRANSFERS} come
 * from this class, and they are named in the language the codebase is written in, like every other
 * identifier in it.
 *
 * <p>This is the <b>floor</b> of category resolution, not the whole of it. The six-priority ladder -
 * self-transfer, direct, learned pattern, durable mapping, classification word, the model - is
 * {@code R2}, and when it arrives this becomes its last rung. Until then it is what makes
 * {@code Z4} possible: a statement that imports end to end with no question and no model, so the
 * skeleton can be proved before the intelligence is written.
 *
 * <h2>Where the category comes from</h2>
 *
 * <p>In order, and each step is a fact the row already carries rather than a guess:
 *
 * <ol>
 *   <li><b>A self-transfer</b> is not spending or income - it gets its own category and stays out of
 *       any merchant question.
 *   <li><b>The bank's own category</b>, when the statement has one. The bank categorised these rows
 *       before anybody here saw them, and borrowing its word is the honest fallback - it is also what
 *       produces a handful of real categories instead of one bucket called Other.
 *   <li><b>The classification word</b>, for rows the bank left uncategorised but the adapter
 *       recognised - a bank fee is a bank fee whatever the statement says.
 *   <li><b>Uncategorised</b>, which is the owner's cue to review after the import.
 * </ol>
 *
 * <p>Everything it decides is marked {@link ResolutionSource#FALLBACK} and <b>provisional</b>, with a
 * confidence of zero. That is not modesty: the forecast and the review screen both read those flags,
 * and a fallback presented as a decision would be a category nobody chose, looking like one somebody
 * did.
 */
public class FallbackCategoryResolver {

    /**
     * The one category this resolver invents rather than borrows.
     *
     * <p>Spelled the way the rest of the repository spells it - {@code CanonicalRow.UNCATEGORIZED} and
     * {@code MappingAction.MAP_TO_UNCATEGORIZED} both use this word, and a cash flow in SETUP already
     * has a category by this name. One word for one thing, in one spelling.
     */
    public static final CategoryName UNCATEGORIZED = new CategoryName("Uncategorized");

    /**
     * Movements between the owner's own accounts, which are neither income nor spending.
     *
     * <p>Borrowed from {@link CategoryLadder#SELF_TRANSFER_CATEGORY}, which takes it from the engine's
     * contract, rather than spelled again here. It read {@code "Self Transfers"} until it turned out the
     * old import path writes the contract's name for the same movement - and self-transfers are
     * {@code 141 of 1193} fixture rows, so two spellings meant two categories for the commonest decision
     * either path makes. {@link #UNCATEGORIZED} stays English because nothing else names that one.
     */
    public static final CategoryName SELF_TRANSFERS = CategoryLadder.SELF_TRANSFER_CATEGORY;

    /**
     * A resolution for every group handed in, so nothing is left open.
     *
     * <p>An empty {@code open} list is what tells the saga to carry straight on to applying the
     * decisions - no model, no questions. A resolver that left groups open here would send the
     * conductor to the classifier, which is the opposite of what Z4 exists to demonstrate.
     */
    public Map<GroupKey, Resolution> resolve(List<GroupSummary> groups) {
        Map<GroupKey, Resolution> settled = new LinkedHashMap<>();
        for (GroupSummary group : groups) {
            settled.put(group.key(), new Resolution(categoryFor(group), null, group.type(),
                    ResolutionSource.FALLBACK, 0, true, reasonFor(group)));
        }
        return settled;
    }

    /**
     * The categories that have to exist in the cash flow before a row can go in.
     *
     * <p>Only the ones it does not already have: provisioning is idempotent anyway, but a plan that
     * lists twenty categories where two are missing says nothing about what this import changed.
     */
    public CategoryPlan planFor(Map<GroupKey, Resolution> settled, CategorySnapshot existing) {
        CategorySnapshot known = existing == null ? CategorySnapshot.empty() : existing;

        CategoryPlan plan = CategoryPlan.empty();
        Set<String> planned = new LinkedHashSet<>();
        for (Resolution resolution : settled.values()) {
            if (known.contains(resolution.category(), resolution.type())) {
                continue;
            }
            if (!planned.add(resolution.category().name() + "|" + resolution.type())) {
                continue;
            }
            plan = plan.plus(resolution.category(), null, resolution.type());
        }
        return plan;
    }

    private CategoryName categoryFor(GroupSummary group) {
        if (group.selfTransfer()) {
            return SELF_TRANSFERS;
        }
        if (isUsable(group.bankCategory())) {
            return new CategoryName(group.bankCategory().trim());
        }
        if (isUsable(group.classificationWord()) && !"UNKNOWN".equals(group.classificationWord())) {
            return new CategoryName(group.classificationWord());
        }
        return UNCATEGORIZED;
    }

    private static String reasonFor(GroupSummary group) {
        if (group.selfTransfer()) {
            return "between the owner's own accounts";
        }
        if (isUsable(group.bankCategory())) {
            return "the bank's own category, pending review";
        }
        if (isUsable(group.classificationWord()) && !"UNKNOWN".equals(group.classificationWord())) {
            return "recognised by its classification word, pending review";
        }
        return "nothing to go on yet - review after the import";
    }

    private static boolean isUsable(String value) {
        return value != null && !value.isBlank();
    }

    /** Kept so a caller does not have to repeat the type, which the group already knows. */
    public static Type typeOf(GroupSummary group) {
        return group.type();
    }
}
