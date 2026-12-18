package com.multi.vidulum.ingestion_conductor.api.value;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.error.ErrorCode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The categories to create before the import, in the order they must be created.
 *
 * <p><b>The order of the list is the contract.</b> {@code CashFlow.apply(CategoryCreatedEvent)}
 * throws when the parent does not exist yet, so a plan that lists a child first fails halfway - and
 * in the module this replaces, that failure is swallowed by
 * {@code catch (Exception) { log.warn; processed++; }}, after which every row of that category fails
 * one by one in the next phase. {@link #validated()} is how a plan says it cannot do that.
 */
public record CategoryPlan(List<CategoryPlanEntry> entries) {

    public CategoryPlan {
        entries = entries == null ? List.of() : List.copyOf(entries);
    }

    public static CategoryPlan empty() {
        return new CategoryPlan(List.of());
    }

    /**
     * This plan, having checked that no child precedes its parent.
     *
     * @throws InvalidCategoryPlanException when it does - better here than halfway through creating
     */
    public CategoryPlan validated() {
        Set<TypedCategory> createdSoFar = new HashSet<>();
        List<CategoryPlanEntry> all = entries;
        Set<TypedCategory> planned = new HashSet<>();
        for (CategoryPlanEntry entry : all) {
            planned.add(new TypedCategory(entry.name(), entry.type()));
        }
        for (CategoryPlanEntry entry : all) {
            if (!entry.isRoot()) {
                TypedCategory parent = new TypedCategory(entry.parent(), entry.type());
                // A parent the plan never creates is assumed to exist in the cash flow already -
                // only a parent this plan is responsible for has to come first.
                if (planned.contains(parent) && !createdSoFar.contains(parent)) {
                    throw new InvalidCategoryPlanException(
                            "category '" + entry.name().name() + "' is planned before its parent '"
                                    + entry.parent().name() + "'");
                }
            }
            createdSoFar.add(new TypedCategory(entry.name(), entry.type()));
        }
        return this;
    }

    @JsonIgnore
    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public int size() {
        return entries.size();
    }

    /** A plan with one more entry appended. */
    public CategoryPlan plus(CategoryName name, CategoryName parent, Type type) {
        List<CategoryPlanEntry> grown = new ArrayList<>(entries);
        grown.add(new CategoryPlanEntry(name, parent, type));
        return new CategoryPlan(grown);
    }

    /** A plan whose order cannot be carried out. Carries {@code INGESTION_PLAN_INVALID}. */
    public static class InvalidCategoryPlanException extends com.multi.vidulum.common.error.BusinessException {

        public InvalidCategoryPlanException(String message) {
            super(message);
        }

        @Override
        public ErrorCode getErrorCode() {
            return ErrorCode.INGESTION_PLAN_INVALID;
        }
    }
}
