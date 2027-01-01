package com.multi.vidulum.ingestion_category_resolution.app;

import com.multi.vidulum.bank_data_ai_categorization.api.PatternMatches;
import com.multi.vidulum.bank_data_ai_categorization.api.PatternSource;
import com.multi.vidulum.bank_data_ai_categorization.api.CategorizationSuggestions;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import com.multi.vidulum.ingestion_category_resolution.domain.CategoryMapping;
import com.multi.vidulum.ingestion_conductor.api.value.CategorySnapshot;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.MappingAction;
import com.multi.vidulum.ingestion_conductor.api.value.MappingId;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import com.multi.vidulum.ingestion_conductor.api.value.Suggestion;
import com.multi.vidulum.ingestion_conductor.api.value.Thresholds;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Task R2: six priorities, one copy, and an order frozen by test.
 *
 * <p>The module this replaces holds the rule twice and the two had drifted - measured:
 * {@code StageTransactionsCommandHandler} numbers its priorities {@code direct, mapping, pattern} in one
 * method and {@code direct, pattern, mapping} in another, <b>in the same file</b>. With 334 of the Nest
 * statement's 402 rows under a single bank word, that order decides whether the owner gets four
 * meaningful categories or one bucket.
 */
@DisplayName("R2: the ladder settles a group by its highest rung, and the order is the contract")
class CategoryLadderTest {

    private static final ZonedDateTime NOW = ZonedDateTime.parse("2026-01-15T10:00:00Z");
    private static final CashFlowId CASH_FLOW = CashFlowId.of("CF10000001");
    private static final Thresholds THRESHOLDS = Thresholds.recommended();

    private final CategoryLadder ladder = new CategoryLadder();

    // ———————————————————————————————————————————————— the order itself

    /**
     * A group that matches <b>everything</b> settles on the top rung.
     *
     * <p>This is the assertion the two drifted copies cannot both satisfy: it hands one group a direct
     * match, a pattern, a mapping, a classification word and an accepted suggestion at once, and expects
     * the answer to be the self-transfer.
     */
    @Test
    @DisplayName("A group matching every rung resolves on the highest one")
    void shouldSettleOnTheHighestRungWhenEverythingMatches() {
        GroupSummary everything = group("g-all", "Przelewy wychodzące", "BANK_FEE", true, Type.OUTFLOW);

        Resolution resolution = ladder.resolve(List.of(everything),
                snapshotWith("Przelewy wychodzące", Type.OUTFLOW),
                List.of(mapping("Przelewy wychodzące", "Taught", Type.OUTFLOW)),
                patternFor("g-all", "Pattern", Type.OUTFLOW),
                List.of(new Suggestion(everything.key(), new CategoryName("Guessed"), null,
                        Type.OUTFLOW, 95, "model")),
                2, THRESHOLDS).resolved().get(everything.key());

        assertThat(resolution.source()).isEqualTo(ResolutionSource.SELF_TRANSFER);
        assertThat(resolution.category()).isEqualTo(CategoryLadder.SELF_TRANSFER_CATEGORY);
    }

    /**
     * A pattern beats a mapping, and the Nest statement is why.
     *
     * <p>A pattern is keyed by counterparty, a mapping by the bank's word - and
     * {@code Przelewy wychodzące} covers the tax office, social security, rent and an accounting
     * subscription alike. A mapping learned from any one of them answers for all 334 rows, so the more
     * specific rung has to win. One of the copies being replaced gets this backwards.
     */
    @Test
    @DisplayName("A pattern outranks a mapping, because a counterparty is more specific than a bank word")
    void shouldPreferPatternOverMapping() {
        GroupSummary taxOffice = group("g-tax", "Przelewy wychodzące", "UNKNOWN", false, Type.OUTFLOW);

        Resolution resolution = ladder.resolve(List.of(taxOffice),
                snapshotWith("Taxes", Type.OUTFLOW),
                List.of(mapping("Przelewy wychodzące", "Transfers", Type.OUTFLOW)),
                patternFor("g-tax", "Taxes", Type.OUTFLOW),
                List.of(), 1, THRESHOLDS).resolved().get(taxOffice.key());

        assertThat(resolution.source()).isEqualTo(ResolutionSource.PATTERN);
        assertThat(resolution.category()).isEqualTo(new CategoryName("Taxes"));
    }

    @Test
    @DisplayName("A direct match outranks a pattern")
    void shouldPreferDirectOverPattern() {
        GroupSummary group = group("g-direct", "Opłaty i prowizje", "UNKNOWN", false, Type.OUTFLOW);

        // Both target categories exist, which is what makes this a test of the order. With only the
        // direct one in the snapshot the pattern rung declines on its own - it refuses to name a category
        // the cash flow does not have - and DIRECT wins whatever the order is. The first version of this
        // test did exactly that and survived swapping the two rungs; the sabotage is what found it.
        CategorySnapshot both = snapshotWith("Opłaty i prowizje", Type.OUTFLOW)
                .with(new CategoryName("Something else"), null, Type.OUTFLOW);

        Resolution resolution = ladder.resolve(List.of(group), both,
                List.of(), patternFor("g-direct", "Something else", Type.OUTFLOW),
                List.of(), 1, THRESHOLDS).resolved().get(group.key());

        assertThat(resolution.source()).isEqualTo(ResolutionSource.DIRECT);
        assertThat(resolution.category()).isEqualTo(new CategoryName("Opłaty i prowizje"));
    }

    @Test
    @DisplayName("A mapping outranks the classification word")
    void shouldPreferMappingOverClassificationWord() {
        GroupSummary bankFee = group("g-fee", "Opłaty i prowizje", "BANK_FEE", false, Type.OUTFLOW);

        Resolution resolution = ladder.resolve(List.of(bankFee), CategorySnapshot.empty(),
                List.of(mapping("Opłaty i prowizje", "Charges", Type.OUTFLOW)),
                PatternMatches.none(), List.of(), 1, THRESHOLDS).resolved().get(bankFee.key());

        assertThat(resolution.source()).isEqualTo(ResolutionSource.MAPPING);
        assertThat(resolution.category()).isEqualTo(new CategoryName("Charges"));
    }

    /**
     * Every rung wins somewhere - the assertion that no priority is dead code.
     *
     * <p><b>Two sources are excluded, and {@link #shouldNeverAnswerWithASourceThatIsNotItsToGive} is
     * what stops that exclusion being a quiet omission.</b> {@code USER} is an owner's own answer, which
     * arrives through a decision rather than a rung; {@code FALLBACK} is the policy's last resort, applied
     * by the conductor when the ladder leaves a group open. Asserting the ladder can emit either would pin
     * behaviour that must not exist.
     */
    @ParameterizedTest
    @EnumSource(value = ResolutionSource.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"USER", "FALLBACK"})
    @DisplayName("Each source wins in some situation, so no rung is unreachable")
    void shouldLetEverySourceWinSomewhere(ResolutionSource source) {
        LadderResult result = situationWhere(source);

        assertThat(result.resolved().values())
                .withFailMessage("no situation makes %s win, so that rung is unreachable", source)
                .isNotEmpty()
                .allSatisfy(resolution -> assertThat(resolution.source()).isEqualTo(source));
    }

    /**
     * The other half of the parameterized test: the two sources the ladder must <b>never</b> produce.
     *
     * <p>Without this, the exclusion above would be a list that quietly grows whenever a rung stops
     * working - which is the failure this session has already found twice in rules that passed because
     * they examined nothing. Here the exclusion is itself asserted: USER and FALLBACK are the sources a
     * group gets from somebody else's decision, and no combination of inputs makes the ladder claim them.
     */
    @Test
    @DisplayName("It never answers USER or FALLBACK, whatever it is given")
    void shouldNeverAnswerWithASourceThatIsNotItsToGive() {
        GroupSummary everything = group("g-all", "Opłaty i prowizje", "BANK_FEE", true, Type.OUTFLOW);

        LadderResult result = ladder.resolve(List.of(everything),
                snapshotWith("Opłaty i prowizje", Type.OUTFLOW),
                List.of(mapping("Opłaty i prowizje", "Charges", Type.OUTFLOW)),
                patternFor("g-all", "Charges", Type.OUTFLOW),
                List.of(new Suggestion(everything.key(), new CategoryName("Guessed"), null,
                        Type.OUTFLOW, 99, "model")),
                2, THRESHOLDS);

        assertThat(result.resolved().values()).extracting(Resolution::source)
                .doesNotContain(ResolutionSource.USER, ResolutionSource.FALLBACK);
    }

    // ———————————————————————————————————————————————— the refusals, each with a measurement

    /**
     * A bank word that names nothing is not a direct match, however well it collides.
     *
     * <p>Measured on the Pekao statement: <b>265 of 791</b> rows carry one of these or nothing (task R9).
     * Treating them as matches would file a quarter of a statement under a category whose name happens to
     * coincide with the bank's way of saying "unspecified".
     */
    @Test
    @DisplayName("Generic bank words are not direct matches even when a category shares the name")
    void shouldNotDirectMatchGenericBankCategories() {
        for (String generic : List.of("Inne", "Bez kategorii", "  ", "Other")) {
            GroupSummary group = group("g-" + generic.trim(), generic, "UNKNOWN", false, Type.OUTFLOW);

            LadderResult result = ladder.resolve(List.of(group), snapshotWith(generic, Type.OUTFLOW),
                    List.of(), PatternMatches.none(), List.of(), 1, THRESHOLDS);

            assertThat(result.resolved())
                    .withFailMessage("'%s' was taken as a category name", generic)
                    .isEmpty();
            assertThat(result.open()).hasSize(1);
        }
    }

    @Test
    @DisplayName("A category of the same name in the other direction is not a match")
    void shouldNotMatchAcrossDirections() {
        GroupSummary outgoing = group("g-dir", "Transfer", "UNKNOWN", false, Type.OUTFLOW);

        LadderResult result = ladder.resolve(List.of(outgoing),
                snapshotWith("Transfer", Type.INFLOW),
                List.of(), PatternMatches.none(), List.of(), 1, THRESHOLDS);

        assertThat(result.resolved())
                .withFailMessage("a refund and a payment were filed under one heading")
                .isEmpty();
    }

    /**
     * A pattern pointing at a category the cash flow no longer has is a stale answer.
     *
     * <p>Following it would plan a category nobody asked for; the group drops to the next rung instead,
     * which is the rule the module being replaced already has.
     */
    @Test
    @DisplayName("A pattern whose target category is gone does not resolve the group")
    void shouldIgnorePatternWhenTargetCategoryDoesNotExist() {
        GroupSummary group = group("g-stale", "Przelewy wychodzące", "UNKNOWN", false, Type.OUTFLOW);

        LadderResult result = ladder.resolve(List.of(group), CategorySnapshot.empty(),
                List.of(), patternFor("g-stale", "Subscriptions", Type.OUTFLOW),
                List.of(), 1, THRESHOLDS);

        assertThat(result.resolved()).isEmpty();
    }

    /** The first pass exists to find out whether the model is needed; taking its answer would hide that. */
    @Test
    @DisplayName("Pass one ignores suggestions even when they are supplied")
    void shouldNotUseAiSuggestionsInPassOne() {
        GroupSummary group = group("g-pass", "Przelewy wychodzące", "UNKNOWN", false, Type.OUTFLOW);

        LadderResult result = ladder.resolve(List.of(group), CategorySnapshot.empty(), List.of(),
                PatternMatches.none(),
                List.of(new Suggestion(group.key(), new CategoryName("Guessed"), null, Type.OUTFLOW,
                        99, "model")),
                1, THRESHOLDS);

        assertThat(result.resolved()).isEmpty();
        assertThat(result.open()).singleElement()
                .satisfies(open -> assertThat(open.reason()).isEqualTo("NEEDS_DECISION"));
    }

    @Test
    @DisplayName("A suggestion between the floor and autoAccept is offered, not taken")
    void shouldOfferCandidateBetweenFloorAndAutoAccept() {
        GroupSummary group = group("g-mid", "Przelewy wychodzące", "UNKNOWN", false, Type.OUTFLOW);

        LadderResult result = ladder.resolve(List.of(group), CategorySnapshot.empty(), List.of(),
                PatternMatches.none(),
                List.of(new Suggestion(group.key(), new CategoryName("Maybe"), null, Type.OUTFLOW,
                        70, "model")),
                2, THRESHOLDS);

        assertThat(result.resolved()).isEmpty();
        assertThat(result.open()).singleElement().satisfies(open -> {
            assertThat(open.reason()).isEqualTo("NEEDS_DECISION");
            assertThat(open.recommended()).isNotNull();
            assertThat(open.options()).hasSize(1);
        });
    }

    /** Below the floor the policy has already judged the guess too weak; offering it asks the owner to audit a model. */
    @Test
    @DisplayName("A suggestion below the floor is not even offered")
    void shouldNotOfferBelowFloor() {
        GroupSummary group = group("g-low", "Przelewy wychodzące", "UNKNOWN", false, Type.OUTFLOW);

        LadderResult result = ladder.resolve(List.of(group), CategorySnapshot.empty(), List.of(),
                PatternMatches.none(),
                List.of(new Suggestion(group.key(), new CategoryName("Wild guess"), null, Type.OUTFLOW,
                        40, "model")),
                2, THRESHOLDS);

        assertThat(result.open()).singleElement().satisfies(open -> {
            assertThat(open.reason()).isEqualTo("LOW_CONFIDENCE");
            assertThat(open.options()).isEmpty();
            assertThat(open.recommended()).isNull();
        });
    }

    // ———————————————————————————————————————————————— what comes out

    @Test
    @DisplayName("Everything a machine decided is provisional, whichever rung decided it")
    void shouldMarkEveryMachineAnswerProvisional() {
        LadderResult result = ladder.resolve(
                List.of(group("g-1", "Opłaty i prowizje", "BANK_FEE", false, Type.OUTFLOW),
                        group("g-2", "Przelewy", "UNKNOWN", true, Type.OUTFLOW)),
                CategorySnapshot.empty(), List.of(), PatternMatches.none(), List.of(), 1, THRESHOLDS);

        assertThat(result.resolved().values()).allSatisfy(resolution ->
                assertThat(resolution.provisional())
                        .withFailMessage("a machine's answer presented as a decision is a category "
                                + "nobody chose looking like one somebody did")
                        .isTrue());
    }

    @Test
    @DisplayName("The plan names only categories the cash flow does not already have")
    void shouldPlanOnlyTheMissingCategories() {
        LadderResult result = ladder.resolve(
                List.of(group("g-have", "Opłaty i prowizje", "UNKNOWN", false, Type.OUTFLOW),
                        // BANK_FEE, not the TAX this once said: TAX is not in the vocabulary, so the
                        // group never settled and the plan was empty for a reason unrelated to the test.
                        group("g-need", "Podatki", "BANK_FEE", false, Type.OUTFLOW)),
                snapshotWith("Opłaty i prowizje", Type.OUTFLOW),
                List.of(), PatternMatches.none(), List.of(), 1, THRESHOLDS);

        assertThat(result.plan().size())
                .withFailMessage("a plan listing categories that already exist says nothing about what "
                        + "this import changed")
                .isEqualTo(1);
    }

    // ———————————————————————————————————————————————— fixtures

    /** One situation per rung, which is what the parameterized test above walks. */
    private LadderResult situationWhere(ResolutionSource source) {
        GroupSummary group = switch (source) {
            case SELF_TRANSFER -> group("s", "Przelewy", "UNKNOWN", true, Type.OUTFLOW);
            case DIRECT, PATTERN, MAPPING -> group("s", "Opłaty i prowizje", "UNKNOWN", false, Type.OUTFLOW);
            case CLASSIFICATION -> group("s", "Nieznane", "BANK_FEE", false, Type.OUTFLOW);
            case AI -> group("s", "Nieznane", "UNKNOWN", false, Type.OUTFLOW);
            case USER, FALLBACK -> throw new IllegalArgumentException(
                    "the ladder never answers " + source + " - see shouldNeverAnswerWithASourceThatIsNotItsToGive");
        };

        return switch (source) {
            case SELF_TRANSFER -> ladder.resolve(List.of(group), CategorySnapshot.empty(), List.of(),
                    PatternMatches.none(), List.of(), 1, THRESHOLDS);
            case DIRECT -> ladder.resolve(List.of(group), snapshotWith("Opłaty i prowizje", Type.OUTFLOW),
                    List.of(), PatternMatches.none(), List.of(), 1, THRESHOLDS);
            case PATTERN -> ladder.resolve(List.of(group), snapshotWith("Fees", Type.OUTFLOW), List.of(),
                    patternFor("s", "Fees", Type.OUTFLOW), List.of(), 1, THRESHOLDS);
            case MAPPING -> ladder.resolve(List.of(group), CategorySnapshot.empty(),
                    List.of(mapping("Opłaty i prowizje", "Charges", Type.OUTFLOW)),
                    PatternMatches.none(), List.of(), 1, THRESHOLDS);
            case CLASSIFICATION -> ladder.resolve(List.of(group), CategorySnapshot.empty(), List.of(),
                    PatternMatches.none(), List.of(), 1, THRESHOLDS);
            case AI -> ladder.resolve(List.of(group), CategorySnapshot.empty(), List.of(),
                    PatternMatches.none(),
                    List.of(new Suggestion(group.key(), new CategoryName("Guessed"), null, Type.OUTFLOW,
                            95, "model")),
                    2, THRESHOLDS);
            case USER, FALLBACK -> throw new IllegalArgumentException("unreachable");
        };
    }

    /**
     * The one rung boundary the other eighteen tests left unpinned.
     *
     * <p>Swapping CLASSIFICATION and AI broke nothing, because the AI rung only fires from pass two and
     * every classification test ran in pass one - so no test ever held both a classification word and a
     * suggestion at once, which is the only situation in which their order decides anything. A
     * recognised bank fee is a bank fee; the model does not get to rename it, however sure it sounds.
     */
    @Test
    void shouldPreferTheClassificationWordOverAConfidentModel() {
        GroupSummary group = group("g-fee", "", "BANK_FEE", false, Type.OUTFLOW);

        Resolution resolution = ladder.resolve(List.of(group), CategorySnapshot.empty(), List.of(),
                PatternMatches.none(),
                List.of(new Suggestion(group.key(), new CategoryName("Guessed"), null, Type.OUTFLOW,
                        99, "model")),
                2, THRESHOLDS).resolved().get(group.key());

        assertThat(resolution.source()).isEqualTo(ResolutionSource.CLASSIFICATION);
        // The vocabulary word is not the category name: the ladder translates BANK_FEE into the English
        // category a person reads in the forecast. Asserting the raw word here would have pinned the
        // adapter's vocabulary into a cash flow's category list.
        assertThat(resolution.category()).isEqualTo(new CategoryName(CategorizationSuggestions
                .AutoCategorizableSuggestion.categoryForClassification("BANK_FEE")));
    }

    /**
     * The classification rung may only name words the vocabulary actually produces.
     *
     * <p>Driven from {@link TransactionClassification#values()} rather than from the map, so the test
     * cannot agree with a typo. Its first version of the map named TAX, LOAN, INSURANCE and SALARY -
     * four words neither side of the text boundary has - and missed CASH_WITHDRAWAL, CASH_DEPOSIT and
     * INTEREST, which it does. The single test of that rung used BANK_FEE, the one live key, so it passed.
     */
    @ParameterizedTest
    @EnumSource(TransactionClassification.class)
    void everyWordHereIsAWordTheVocabularyProduces(TransactionClassification word) {
        GroupSummary group = group("g-" + word, "", word.name(), false, Type.OUTFLOW);

        LadderResult result = ladder.resolve(List.of(group), CategorySnapshot.empty(), List.of(),
                PatternMatches.none(), List.of(), 1, THRESHOLDS);

        boolean settled = result.resolved().containsKey(group.key());
        // Three words settle nothing here, each for its own reason. MERCHANT names a counterparty, not a
        // category; UNKNOWN is the adapter saying nothing. SELF_TRANSFER is the interesting one: the rung
        // above keys on GroupSummary.selfTransfer, which RowValidator computes from the owner's actual
        // accounts - so the adapter merely *saying* self-transfer must not settle it. When the two
        // disagree, the owned-accounts check is the one that looked.
        if (word == TransactionClassification.MERCHANT || word == TransactionClassification.UNKNOWN
                || word == TransactionClassification.SELF_TRANSFER) {
            assertThat(settled)
                    .withFailMessage("'%s' settles nothing here, yet the ladder answered", word)
                    .isFalse();
        } else {
            assertThat(settled)
                    .withFailMessage("the vocabulary produces '%s' and this rung has nothing for it, so "
                            + "the group waits for the model over a fact the adapter already stated", word)
                    .isTrue();
            assertThat(result.resolved().get(group.key()).source())
                    .isEqualTo(ResolutionSource.CLASSIFICATION);
        }
    }

    private static GroupSummary group(String key, String bankCategory, String classificationWord,
                                      boolean selfTransfer, Type type) {
        return new GroupSummary(new GroupKey(key), type, 10,
                Money.of(new BigDecimal("100.00"), "PLN"), List.of("sample"), "MERCHANT",
                bankCategory, classificationWord, selfTransfer, 0.5);
    }

    private static CategorySnapshot snapshotWith(String category, Type type) {
        return CategorySnapshot.empty().with(new CategoryName(category), null, type);
    }

    private static CategoryMapping mapping(String bankCategory, String target, Type type) {
        return new CategoryMapping(MappingId.of("MAP-1"), CASH_FLOW, bankCategory,
                new CategoryName(target), null, type, MappingAction.CREATE_NEW, null,
                ResolutionSource.USER, NOW, NOW, null);
    }

    private static PatternMatches patternFor(String groupKey, String category, Type type) {
        return new PatternMatches(Map.of(groupKey,
                new PatternMatches.Match("pattern", category, null, type, 88, PatternSource.USER)));
    }
}
