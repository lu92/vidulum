package com.multi.vidulum.ingestion_conductor.api.value;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The cash flow's category tree in the shape the workers need - and nothing else.
 *
 * <p><b>Not {@code CashFlowSkeletonView} on a topic.</b> The skeleton also carries the owner, the
 * phase, the active and start periods and the import window; none of the category workers need any of
 * them, and {@code ImportWindow} is cashflow's own rule, which has no business circulating on
 * ingestion's topics. The conductor builds this from the skeleton in one place.
 *
 * <p><b>A list of entries rather than a set plus a parent map, and that was decided by the wire.</b>
 * The first shape here was {@code Map<TypedCategory, CategoryName> parents}; Jackson has no key
 * deserialiser for a record, so the instruction carrying it serialised and could not be read back -
 * "cannot find a (Map) Key deserializer". Putting the parent on the entry removes the map, and the
 * lookups below iterate: a cash flow has tens of categories, not thousands.
 */
public record CategorySnapshot(List<CategoryEntry> categories) {

    public CategorySnapshot {
        categories = categories == null ? List.of() : List.copyOf(categories);
    }

    public static CategorySnapshot empty() {
        return new CategorySnapshot(List.of());
    }

    /** Convenience for callers that have no parent information - every category is treated as a root. */
    public static CategorySnapshot of(Set<TypedCategory> flat) {
        List<CategoryEntry> entries = new ArrayList<>();
        for (TypedCategory category : flat) {
            entries.add(new CategoryEntry(category.name(), null, category.type()));
        }
        return new CategorySnapshot(entries);
    }

    /**
     * The category of that name on that side, ignoring case.
     *
     * <p>Ignoring case because the caller is usually holding a word a bank wrote. Restricted to one
     * side for the reason {@link TypedCategory} exists at all: a cash flow may hold "Transfer" as both
     * income and expense, and answering about one with the other is a quiet mistake.
     */
    public Optional<CategoryName> findIgnoringCase(String rawName, Type type) {
        if (rawName == null || rawName.isBlank() || type == null) {
            return Optional.empty();
        }
        String normalized = rawName.trim().toLowerCase();
        return categories.stream()
                .filter(entry -> entry.type() == type)
                .map(CategoryEntry::name)
                .filter(name -> name.name().toLowerCase().equals(normalized))
                .findFirst();
    }

    /**
     * The parent, or null when the category is top-level or unknown.
     *
     * <p><b>The {@code findFirst} comes after the {@code map}, and that order is the whole fix.</b> The
     * other way round - {@code .map(CategoryEntry::parent).findFirst()} - throws
     * {@code NullPointerException} for exactly the case this method documents, because
     * {@code findFirst} refuses a null element. It stood that way until the category ladder (R2) became
     * its first production caller; its only test asked about a subcategory, so the top-level path, the
     * one the javadoc describes, was never taken.
     */
    public CategoryName parentOf(CategoryName name, Type type) {
        if (name == null || type == null) {
            return null;
        }
        return categories.stream()
                .filter(entry -> entry.type() == type && entry.name().equals(name))
                .findFirst()
                .map(CategoryEntry::parent)
                .orElse(null);
    }

    public boolean contains(CategoryName name, Type type) {
        return name != null && type != null && categories.stream()
                .anyMatch(entry -> entry.type() == type && entry.name().equals(name));
    }

    /** A snapshot with one more category - what PROVISION_CATEGORIES has effectively produced. */
    public CategorySnapshot with(CategoryName name, CategoryName parent, Type type) {
        List<CategoryEntry> grown = new ArrayList<>(categories);
        grown.add(new CategoryEntry(name, parent, type));
        return new CategorySnapshot(grown);
    }
}
