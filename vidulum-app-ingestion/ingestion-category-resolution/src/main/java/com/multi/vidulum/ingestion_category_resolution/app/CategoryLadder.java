package com.multi.vidulum.ingestion_category_resolution.app;

import com.multi.vidulum.bank_data_ai_categorization.api.CategorizationSuggestions;
import com.multi.vidulum.bank_data_ai_categorization.api.PatternMatches;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import com.multi.vidulum.ingestion_category_resolution.domain.CategoryMapping;
import com.multi.vidulum.ingestion_conductor.api.value.*;

import java.util.*;

/**
 * Which category a group of rows belongs to - decided in one place, in one order.
 *
 * <h2>The order is the contract</h2>
 *
 * <pre>
 * -1  SELF_TRANSFER   staging already saw the owner's own IBAN on the other side
 *  0  DIRECT          the bank's word is already a category in this cash flow
 *  1  PATTERN         a merchant this cash flow has been taught, per counterparty
 *  2  MAPPING         a bank word this cash flow has been taught, per word
 *  3  CLASSIFICATION  the adapter recognised what kind of transaction it is
 *  4  AI              a model's suggestion, on the second pass, at or above autoAccept
 *  5  (open)          the owner is asked, or the fallback decides - the conductor's call
 * </pre>
 *
 * <p><b>PATTERN above MAPPING, and the fixture says why.</b> A pattern is keyed by counterparty, a
 * mapping by the bank's word - and the bank's word is often far too coarse. On the Nest statement
 * {@code Przelewy wychodzące} covers <b>334 of 402 rows</b>: the tax office, social security, rent and
 * an accounting subscription, all under one heading that says <i>how</i> money moved rather than
 * <i>what for</i>. A mapping learned from any one of those groups would answer for all of them, so the
 * more specific rung has to win.
 *
 * <h2>Why this class exists</h2>
 *
 * <p>The module it replaces holds this rule <b>twice</b> - {@code StageTransactionsCommandHandler} (764
 * lines) and {@code RevalidateStagingCommandHandler} (437) - and the two had already drifted. Measured:
 * the first file numbers its priorities {@code direct, mapping, pattern} in one method and
 * {@code direct, pattern, mapping} in another, so <b>within a single file</b> a pattern beats a mapping
 * in one path and loses in the other. With 334 rows under one bank word, that order decides whether the
 * owner gets four meaningful categories or one bucket.
 *
 * <p><b>A pure function.</b> No repository, no clock, no calls out: everything it needs arrives as an
 * argument, which is what lets the whole priority table be a millisecond unit test rather than a
 * scenario. {@code matchLearned} is called <b>once per pass</b> by the caller and handed in - asking it
 * per group would be thirty-eight requests for one answer, the measurement this family is built on.
 *
 * @see <a href="file:../../../../../../../../../docs/features-backlog/ingestion-conductor-design/07-ingestion-category-resolution.md">specification 07 §A</a>
 */
public final class CategoryLadder {

    /**
     * Bank words that name nothing, and so are not a direct match even when a category shares the name.
     *
     * <p>Measured on the Pekao statement: {@code 265 of 791} rows carry one of these or nothing at all
     * (task R9). Treating them as a match would file a quarter of a statement under a category whose
     * name happens to collide with the bank's way of saying "unspecified".
     */
    /**
     * The self-transfer category, spelled once.
     *
     * <p>Taken from the engine's contract rather than invented here, because the old import path writes
     * this exact name and {@code 141 of 1193} fixture rows are self-transfers - the single most common
     * thing both paths decide. Two spellings would have meant two categories for the same movement in
     * any cash flow touched by both.
     */
    static final CategoryName SELF_TRANSFER_CATEGORY = new CategoryName(
            CategorizationSuggestions.AutoCategorizableSuggestion
                    .categoryForClassification(TransactionClassification.SELF_TRANSFER.name()));

    private static final Set<String> MEANINGLESS_BANK_WORDS =
            Set.of("inne", "bez kategorii", "brak", "nieokreślone", "pozostałe", "other", "uncategorized");

    /**
     * Settles every group it can and reports the rest with what it had to offer.
     *
     * @param pass       1 is the free ladder - suggestions are ignored even when present, because the
     *                   first pass exists to find out whether a model is needed at all
     * @param thresholds the owner's policy, handed in rather than decided here
     */
    public LadderResult resolve(List<GroupSummary> groups,
                                CategorySnapshot categories,
                                List<CategoryMapping> mappings,
                                PatternMatches learned,
                                List<Suggestion> suggestions,
                                int pass,
                                Thresholds thresholds) {

        CategorySnapshot known = categories == null ? CategorySnapshot.empty() : categories;
        Map<GroupKey, Suggestion> suggested = suggestionsByGroup(suggestions);

        Map<GroupKey, Resolution> resolved = new LinkedHashMap<>();
        List<LadderResult.OpenGroup> open = new ArrayList<>();

        for (GroupSummary group : groups == null ? List.<GroupSummary>of() : groups) {
            Optional<Resolution> settled = settle(group, known, mappings, learned,
                    suggested.get(group.key()), pass, thresholds);

            if (settled.isPresent()) {
                resolved.put(group.key(), settled.get());
            } else {
                open.add(openGroupFor(group, suggested.get(group.key()), thresholds));
            }
        }
        return new LadderResult(resolved, open, planFor(resolved, known));
    }

    /** The ladder itself: the first rung that answers, wins. */
    private Optional<Resolution> settle(GroupSummary group, CategorySnapshot known,
                                        List<CategoryMapping> mappings, PatternMatches learned,
                                        Suggestion suggestion, int pass, Thresholds thresholds) {

        if (group.selfTransfer()) {
            return Optional.of(resolution(SELF_TRANSFER_CATEGORY, accountManagementParent(), group,
                    ResolutionSource.SELF_TRANSFER, 100, "between the owner's own accounts"));
        }

        Optional<CategoryName> direct = directMatch(group, known);
        if (direct.isPresent()) {
            return Optional.of(resolution(direct.get(), known.parentOf(direct.get(), group.type()), group,
                    ResolutionSource.DIRECT, 100, "the bank's word is already a category here"));
        }

        Optional<Resolution> pattern = fromPattern(group, known, learned);
        if (pattern.isPresent()) {
            return pattern;
        }

        Optional<CategoryMapping> mapping = mappingFor(group, mappings);
        if (mapping.isPresent()) {
            CategoryMapping found = mapping.get();
            return Optional.of(resolution(found.targetCategoryName(), found.parentCategoryName(), group,
                    ResolutionSource.MAPPING, 100, "this cash flow was taught what this bank word means"));
        }

        Optional<CategoryName> word = fromClassificationWord(group);
        if (word.isPresent()) {
            return Optional.of(resolution(word.get(), accountManagementParent(), group,
                    ResolutionSource.CLASSIFICATION, 100, "recognised by its classification word"));
        }

        // Pass one ignores suggestions even when the caller supplied them: its purpose is to find out
        // whether the model is needed, and taking its answer here would make that question unanswerable.
        if (pass >= 2 && suggestion != null && suggestion.confidence() >= thresholds.autoAccept()) {
            return Optional.of(resolution(suggestion.category(), suggestion.parent(), group,
                    ResolutionSource.AI, suggestion.confidence(), suggestion.reason()));
        }
        return Optional.empty();
    }

    /**
     * The bank's word, when this cash flow already has a category by that name in that direction.
     *
     * <p>Two refusals, both measured. A word from {@link #MEANINGLESS_BANK_WORDS} is not a match however
     * well it collides, and direction is part of the question - "Transfer" as income and "Transfer" as
     * spending are two categories, so matching across them would file a refund as a payment.
     */
    private Optional<CategoryName> directMatch(GroupSummary group, CategorySnapshot known) {
        String word = group.bankCategory();
        if (word == null || word.isBlank()
                || MEANINGLESS_BANK_WORDS.contains(word.trim().toLowerCase(Locale.ROOT))) {
            return Optional.empty();
        }
        return known.findIgnoringCase(word, group.type());
    }

    /**
     * A counterparty this cash flow has been taught - <b>only if the target category still exists</b>.
     *
     * <p>A pattern pointing at a category the owner has since removed is a stale answer, and following it
     * would plan a category nobody asked for. The group drops to the next rung instead, which is the
     * rule the module being replaced already has.
     */
    private Optional<Resolution> fromPattern(GroupSummary group, CategorySnapshot known,
                                             PatternMatches learned) {
        if (learned == null || learned.isEmpty()) {
            return Optional.empty();
        }
        return learned.forTransaction(group.key().value())
                .filter(match -> match.type() == group.type())
                .map(match -> new PatternCandidate(match.category(), match.parentCategory(),
                        match.confidence()))
                .filter(candidate -> known.contains(new CategoryName(candidate.category()), group.type()))
                .map(candidate -> resolution(new CategoryName(candidate.category()),
                        candidate.parent() == null ? null : new CategoryName(candidate.parent()),
                        group, ResolutionSource.PATTERN, candidate.confidence(),
                        "a counterparty this cash flow has seen before"));
    }

    private Optional<CategoryMapping> mappingFor(GroupSummary group, List<CategoryMapping> mappings) {
        if (mappings == null || group.bankCategory() == null) {
            return Optional.empty();
        }
        return mappings.stream()
                .filter(mapping -> mapping.answersFor(group.bankCategory(), group.type()))
                .findFirst();
    }

    /**
     * The category a classification word settles on, asked of the one place that already knows.
     *
     * <p><b>This rung is the one a foreign statement does not disturb.</b> The words are
     * {@link TransactionClassification} constants - the <i>adapter's</i> vocabulary, not the bank's text -
     * so a German or Spanish statement yields the same {@code BANK_FEE} as a Polish one. The rung above,
     * {@link #directMatch}, is the language-bound one.
     *
     * <p><b>Why the contract and not a map here.</b> This class briefly carried its own, which named four
     * words the vocabulary does not have - TAX, LOAN, INSURANCE, SALARY, zero rows in 1193 across both
     * statements - and missed three it does. Worse, it was a <i>third</i> copy of a mapping the engine's
     * contract already held, in a different language, so one bank fee would have become
     * "Opłaty bankowe" through the old import path and "Bank fees" through this one: two categories for
     * one fact, summed separately in the forecast. {@link CategorizationSuggestions} is the single copy,
     * it covers exactly the live vocabulary, and it carries the parent this rung had no idea about.
     *
     * <p><b>{@code SELF_TRANSFER} is refused here deliberately</b>, even though the contract has a name
     * for it. The rung above keys on {@link GroupSummary#selfTransfer()}, which {@code RowValidator}
     * computes from the owner's actual accounts; the adapter merely <i>saying</i> self-transfer must not
     * settle it. When the two disagree, the owned-accounts check is the one that looked - and a
     * disagreement is exactly when a decision is wanted, not an automatic answer.
     */
    private Optional<CategoryName> fromClassificationWord(GroupSummary group) {
        String word = group.classificationWord();
        if (word == null || word.isBlank() || "UNKNOWN".equals(word)
                || TransactionClassification.SELF_TRANSFER.name().equals(word)) {
            return Optional.empty();
        }
        return Optional.ofNullable(
                        CategorizationSuggestions.AutoCategorizableSuggestion.categoryForClassification(word))
                .map(CategoryName::new);
    }

    /** The parent every category this ladder provisions from a classification word hangs under. */
    private static CategoryName accountManagementParent() {
        return new CategoryName(CategorizationSuggestions.AutoCategorizableSuggestion.PARENT_CATEGORY);
    }

    /**
     * What to show for a group nobody settled.
     *
     * <p>A suggestion between the floor and {@code autoAccept} becomes a candidate with a recommendation;
     * one below the floor is dropped and the reason says so, because offering a guess the policy already
     * judged too weak would be asking the owner to audit the model.
     */
    private LadderResult.OpenGroup openGroupFor(GroupSummary group, Suggestion suggestion,
                                                Thresholds thresholds) {
        if (suggestion == null) {
            return new LadderResult.OpenGroup(group, List.of(), null, "NO_CANDIDATE");
        }
        if (suggestion.confidence() < thresholds.askFloor()) {
            return new LadderResult.OpenGroup(group, List.of(), null, "LOW_CONFIDENCE");
        }
        Option candidate = new Option(MappingAction.CREATE_NEW, suggestion.category(),
                suggestion.parent(), group.type(), suggestion.confidence(), ResolutionSource.AI,
                suggestion.reason());
        return new LadderResult.OpenGroup(group, List.of(candidate), candidate, "NEEDS_DECISION");
    }

    /**
     * The categories that have to exist before any of this can be imported.
     *
     * <p>Only the ones the cash flow does not already have: provisioning is idempotent anyway, but a plan
     * listing twenty categories where two are missing says nothing about what this import changed.
     */
    private CategoryPlan planFor(Map<GroupKey, Resolution> resolved, CategorySnapshot known) {
        CategoryPlan plan = CategoryPlan.empty();
        Set<String> planned = new LinkedHashSet<>();

        for (Resolution resolution : resolved.values()) {
            if (known.contains(resolution.category(), resolution.type())) {
                continue;
            }
            if (!planned.add(resolution.category().name() + "|" + resolution.type())) {
                continue;
            }
            plan = plan.plus(resolution.category(), resolution.parent(), resolution.type());
        }
        return plan;
    }

    private static Resolution resolution(CategoryName category, CategoryName parent, GroupSummary group,
                                         ResolutionSource source, int confidence, String reason) {
        // Everything but a user's own answer is provisional: the forecast and the review screen read that
        // flag, and a machine's answer presented as a decision is a category nobody chose looking like
        // one somebody did.
        return new Resolution(category, parent, group.type(), source, confidence, true, reason);
    }

    private static Map<GroupKey, Suggestion> suggestionsByGroup(List<Suggestion> suggestions) {
        if (suggestions == null) {
            return Map.of();
        }
        Map<GroupKey, Suggestion> byGroup = new LinkedHashMap<>();
        suggestions.forEach(suggestion -> byGroup.putIfAbsent(suggestion.key(), suggestion));
        return byGroup;
    }

    private record PatternCandidate(String category, String parent, int confidence) {
    }
}
