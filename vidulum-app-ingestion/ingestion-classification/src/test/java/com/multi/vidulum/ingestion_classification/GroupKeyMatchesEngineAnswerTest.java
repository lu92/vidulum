package com.multi.vidulum.ingestion_classification;

import com.multi.vidulum.bank_data_ai_categorization.api.CategorizationSuggestions.AutoCategorizableSuggestion;
import com.multi.vidulum.bank_data_ai_categorization.api.CategorizationSuggestions.ContextMapping;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The two ways of naming one group, and whether they still agree.
 *
 * <p>Ingestion groups rows under a {@link GroupKey}. The categorisation engine groups the same
 * transactions itself and answers per group - {@code ContextMapping} keyed by (pattern, bankCategory),
 * {@code AutoCategorizableSuggestion} keyed by the classification word. Mapping its answers back is
 * {@code L3}'s job; this is the test that tells L3 what it may assume, so that mapping is not written
 * by guessing.
 *
 * <p>It lives here rather than in {@code ingestion-canonical} because only this module has a reason to
 * see both vocabularies: it is the one that translates between them. Canonical is a leaf with two
 * dependencies and giving it the engine's contract, even at test scope, would widen it for a test
 * about somebody else's type.
 *
 * <h2>The part that does not agree, and must not be papered over</h2>
 *
 * <p><b>The engine's {@code pattern} is not the merchant ingestion keyed on.</b> Measured in its code,
 * not inferred from its javadoc: {@code PatternDeduplicator} groups by
 * {@code normalizer.normalize(transaction.effectiveMerchant())}, and {@code TransactionNameNormalizer}
 * upper-cases, strips account numbers, dates, addresses, cities, post codes and times, collapses
 * whitespace and then keeps the first few words. {@link GroupKey#ofMerchant} uses
 * {@code effectiveMerchant()} raw.
 *
 * <p>So a round trip closes only where normalising changes nothing - and <b>the normaliser is not part
 * of the engine's contract</b>, it lives in the implementation. Ingestion therefore cannot reproduce a
 * pattern, and L3 must not try: it has to match the engine's answer against the keys it already holds,
 * tolerantly, and report a suggestion that matches nothing rather than drop it. That last clause is
 * already L3's definition of done; this test is why it is there.
 */
@DisplayName("A group key and the engine's answer name the same group, except where the engine normalises")
class GroupKeyMatchesEngineAnswerTest {

    // ——————————————————————————————————————————————————— the half that agrees exactly

    /**
     * Every word that settles a category on its own becomes {@code CLASS|WORD}, both sides.
     *
     * <p>Exhaustive over the enum rather than a list of examples: a seventh classification added to
     * canonical has to make a decision here, and a hand-written list is the thing that silently does
     * not.
     */
    @ParameterizedTest
    @EnumSource(value = TransactionClassification.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"MERCHANT", "UNKNOWN"})
    void anAutoCategorizableWordIsTheWholeGroupKey(TransactionClassification classification) {
        AutoCategorizableSuggestion answer = engineSuggestionFor(classification);

        assertThat(GroupKey.ofClassification(classification))
                .isEqualTo(new GroupKey("CLASS|" + answer.classification()));
    }

    /**
     * The exclusion list above and {@code isAutoCategorizeable()} must mean the same thing.
     *
     * <p>Two ways of saying "every word except MERCHANT and UNKNOWN", and the parameterised test is
     * written in terms of one while the production rule is the other. The first version of that test
     * skipped the two with an early {@code return}, which made two of its runs assert nothing at all -
     * green, and blind. This is what keeps the list honest instead.
     */
    @Test
    void theExcludedWordsAreExactlyTheOnesThatSettleNothing() {
        assertThat(Arrays.stream(TransactionClassification.values())
                .filter(word -> !word.isAutoCategorizeable())
                .map(Enum::name)
                .toList())
                .containsExactlyInAnyOrder("MERCHANT", "UNKNOWN");
    }

    /**
     * The engine's own category policy only names words this side knows.
     *
     * <p>{@code categoryForClassification} is the engine's hard-coded map from a word to a Polish
     * subcategory. Every word it has a policy for must be a word {@link TransactionClassification}
     * recognises, or the engine would be answering about a group ingestion cannot address at all.
     */
    @Test
    void everyWordTheEngineHasAPolicyForIsAWordThisSideKnows() {
        List<String> withAPolicy = Arrays.stream(TransactionClassification.values())
                .map(Enum::name)
                .filter(word -> AutoCategorizableSuggestion.categoryForClassification(word) != null)
                .toList();

        assertThat(withAPolicy)
                .as("the engine's policy covers these words, so they are the shared vocabulary")
                .isNotEmpty();
        assertThat(withAPolicy).allSatisfy(word ->
                assertThat(TransactionClassification.fromString(word))
                        .withFailMessage("the engine has a category for '%s' and this side reads it as "
                                + "UNKNOWN - a suggestion about it could not be placed", word)
                        .isNotEqualTo(TransactionClassification.UNKNOWN));
    }

    /** The merchant key is (pattern, bankCategory, direction) and the engine answers with all three. */
    @Test
    void aContextMappingCarriesEveryComponentOfAMerchantGroupKey() {
        ContextMapping answer = engineMappingFor("ŻABKA", "Zakupy kartą", Type.OUTFLOW);

        assertThat(GroupKey.ofMerchant(answer.pattern(), answer.bankCategory(), answer.type()))
                .isEqualTo(new GroupKey("MERCHANT|ŻABKA|Zakupy kartą|OUTFLOW"));
    }

    /**
     * A missing bank category is the empty string on both sides, so the keys still meet.
     *
     * <p>The engine writes {@code dto.bankCategory != null ? dto.bankCategory : ""} and
     * {@code GroupKey} sanitises a null component to {@code ""}. Two independent decisions that happen
     * to agree - which is precisely the kind that stops agreeing without a test.
     */
    @Test
    void aMissingBankCategoryBecomesTheSameEmptyStringOnBothSides() {
        ContextMapping answer = engineMappingFor("BLIK", null, Type.OUTFLOW);

        assertThat(answer.bankCategory()).isEmpty();
        assertThat(GroupKey.ofMerchant(answer.pattern(), answer.bankCategory(), answer.type()))
                .isEqualTo(GroupKey.ofMerchant("BLIK", null, Type.OUTFLOW));
    }

    /** A pattern carrying the separator cannot forge components, so it still names one group. */
    @Test
    void aPatternContainingTheSeparatorStillNamesOneGroup() {
        ContextMapping answer = engineMappingFor("A|B", "Zakupy", Type.OUTFLOW);

        assertThat(GroupKey.ofMerchant(answer.pattern(), answer.bankCategory(), answer.type()))
                .as("four components, not five - otherwise two merchants could collide on one key")
                .isEqualTo(new GroupKey("MERCHANT|A/B|Zakupy|OUTFLOW"))
                .isEqualTo(GroupKey.ofMerchant("A|B", "Zakupy", Type.OUTFLOW));
    }

    // ——————————————————————————————————————————————————— the half that does not

    /**
     * Case alone breaks equality, and the engine answers in upper case.
     *
     * <p>{@code normalize} starts with {@code name.toUpperCase()}, so a row whose merchant column reads
     * "Żabka" is grouped by ingestion under {@code MERCHANT|Żabka|…} and reported by the engine as
     * {@code ŻABKA}. The engine's own re-matching uses {@code equalsIgnoreCase} - it is tolerant with
     * itself. <b>L3 must be too</b>; plain {@code GroupKey} equality would drop the answer.
     */
    @Test
    void theSameMerchantInAnotherCaseIsADifferentKey() {
        assertThat(GroupKey.ofMerchant("ŻABKA", "Zakupy kartą", Type.OUTFLOW))
                .withFailMessage("if these ever become equal, GroupKey has started normalising and this "
                        + "test - and L3's matching - need rewriting, not deleting")
                .isNotEqualTo(GroupKey.ofMerchant("Żabka", "Zakupy kartą", Type.OUTFLOW));
    }

    /**
     * And case is the mild case: the engine also strips noise the key keeps.
     *
     * <p>A card payment named "ZABKA NYSA 12/03/2025 REF 889211" is one row ingestion keys whole. The
     * engine reports a pattern with the date and the reference removed. There is no function on this
     * side of the boundary that turns one into the other - {@code TransactionNameNormalizer} is in the
     * engine's implementation, not its api - which is the measured reason L3 matches rather than
     * recomputes.
     */
    @Test
    void theEnginesPatternCannotBeRebuiltFromThisSide() {
        String asTheRowReadsIt = "ZABKA NYSA 12/03/2025 REF 889211";
        String asTheEngineReportsIt = "ZABKA NYSA";

        assertThat(GroupKey.ofMerchant(asTheRowReadsIt, "Zakupy kartą", Type.OUTFLOW))
                .isNotEqualTo(GroupKey.ofMerchant(asTheEngineReportsIt, "Zakupy kartą", Type.OUTFLOW));
    }

    // ——————————————————————————————————————————————————— fixtures shaped like the engine's answers

    private static AutoCategorizableSuggestion engineSuggestionFor(TransactionClassification word) {
        return new AutoCategorizableSuggestion(word.name(),
                AutoCategorizableSuggestion.categoryForClassification(word.name()),
                AutoCategorizableSuggestion.PARENT_CATEGORY, Type.OUTFLOW, 3,
                new BigDecimal("12.00"), List.of("a", "b", "c"));
    }

    private static ContextMapping engineMappingFor(String pattern, String bankCategory, Type type) {
        return new ContextMapping(pattern,
                // The engine's own substitution for a missing bank category.
                bankCategory != null ? bankCategory : "",
                "Zakupy codzienne", "Dom", type, 95, "MERCHANT", false,
                "looks like a convenience store", 3, new BigDecimal("12.00"));
    }
}
