package com.multi.vidulum.ingestion_category_resolution.app;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.value.CategoryPlan;
import com.multi.vidulum.ingestion_conductor.api.value.CategorySnapshot;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The floor of category resolution: what a group gets when nobody has been asked and no model has run.
 *
 * <p>Four sources in order, each a fact the row already carries rather than a guess - and the order is
 * the test, because a fallback that reached for its last resort first would bury every statement in one
 * bucket called Uncategorised.
 */
@DisplayName("Every group gets a category from what the statement already said, and nothing stays open")
class FallbackCategoryResolverTest {

    private final FallbackCategoryResolver resolver = new FallbackCategoryResolver();

    @Test
    void shouldGiveASelfTransferItsOwnCategoryWhateverElseItLooksLike() {
        Resolution settled = resolve(group(GroupKey.selfTransfer(), "Zakupy kartą", "MERCHANT", true));

        assertThat(settled.category()).isEqualTo(FallbackCategoryResolver.SELF_TRANSFERS);
        assertThat(settled.reason()).contains("own accounts");
    }

    /** The bank categorised these rows before anybody here saw them; borrowing its word is the floor. */
    @Test
    void shouldBorrowTheBanksOwnCategoryWhenThereIsOne() {
        assertThat(resolve(group(merchantKey(), "Zakupy kartą", "MERCHANT", false)).category())
                .isEqualTo(new CategoryName("Zakupy kartą"));
    }

    /** A bank fee is a bank fee whatever the statement called it. */
    @Test
    void shouldFallBackToTheClassificationWordWhenTheBankSaidNothing() {
        assertThat(resolve(group(merchantKey(), null, "BANK_FEE", false)).category())
                .isEqualTo(new CategoryName("BANK_FEE"));
    }

    /** UNKNOWN is the adapter saying it does not know - not a category name. */
    @Test
    void shouldNotTurnUnknownIntoACategory() {
        assertThat(resolve(group(merchantKey(), null, "UNKNOWN", false)).category())
                .isEqualTo(FallbackCategoryResolver.UNCATEGORIZED);
        assertThat(resolve(group(merchantKey(), "   ", null, false)).category())
                .isEqualTo(FallbackCategoryResolver.UNCATEGORIZED);
    }

    /**
     * Everything it decides is provisional, with no confidence claimed.
     *
     * <p>Those two flags are read by the review screen and the forecast. A fallback presented as a
     * decision would be a category nobody chose, looking like one somebody did.
     */
    @Test
    void shouldMarkEverythingProvisionalAndUnconfident() {
        assertThat(resolve(group(merchantKey(), "Zakupy kartą", "MERCHANT", false)))
                .satisfies(settled -> {
                    assertThat(settled.provisional()).isTrue();
                    assertThat(settled.confidence()).isZero();
                    assertThat(settled.source()).isEqualTo(ResolutionSource.FALLBACK);
                });
    }

    /** Nothing open is what tells the saga to carry on instead of asking the model. */
    @Test
    void shouldSettleEveryGroupHandedIn() {
        List<GroupSummary> groups = List.of(
                group(merchantKey(), "Zakupy kartą", "MERCHANT", false),
                group(GroupKey.ofMerchant("ORLEN", "Paliwo", Type.OUTFLOW), "Paliwo", "MERCHANT", false),
                group(GroupKey.selfTransfer(), null, "SELF_TRANSFER", true));

        assertThat(resolver.resolve(groups)).hasSize(3).containsOnlyKeys(
                groups.get(0).key(), groups.get(1).key(), groups.get(2).key());
    }

    // ——————————————————————————————————————————————————— the plan

    @Test
    void shouldPlanOneEntryPerDistinctCategoryAndDirection() {
        Map<GroupKey, Resolution> settled = resolver.resolve(List.of(
                group(merchantKey(), "Zakupy kartą", "MERCHANT", false),
                group(GroupKey.ofMerchant("ŻABKA", "Zakupy kartą", Type.OUTFLOW), "Zakupy kartą",
                        "MERCHANT", false),
                group(GroupKey.ofMerchant("PENSJA", "Wynagrodzenie", Type.INFLOW), "Wynagrodzenie",
                        "MERCHANT", false)));

        CategoryPlan plan = resolver.planFor(settled, CategorySnapshot.empty());

        assertThat(plan.size())
                .as("two categories, not three - the same word twice in one direction is one category")
                .isEqualTo(2);
    }

    /** A plan listing what the cash flow already has says nothing about what this import changed. */
    @Test
    void shouldLeaveOutCategoriesTheCashFlowAlreadyHas() {
        Map<GroupKey, Resolution> settled =
                resolver.resolve(List.of(group(merchantKey(), "Zakupy kartą", "MERCHANT", false)));

        CategoryPlan plan = resolver.planFor(settled,
                CategorySnapshot.empty().with(new CategoryName("Zakupy kartą"), null, Type.OUTFLOW));

        assertThat(plan.isEmpty()).isTrue();
    }

    /** One word can be a category on both sides of a cash flow, and they are two categories. */
    @Test
    void shouldPlanTheSameWordTwiceWhenTheDirectionsDiffer() {
        Map<GroupKey, Resolution> settled = resolver.resolve(List.of(
                group(GroupKey.ofMerchant("A", "Transfer", Type.OUTFLOW), "Transfer", "MERCHANT", false),
                group(GroupKey.ofMerchant("B", "Transfer", Type.INFLOW), "Transfer", "MERCHANT", false)));

        assertThat(resolver.planFor(settled, CategorySnapshot.empty()).size()).isEqualTo(2);
    }

    private Resolution resolve(GroupSummary group) {
        return resolver.resolve(List.of(group)).get(group.key());
    }

    private static GroupKey merchantKey() {
        return GroupKey.ofMerchant("ŻABKA", "Zakupy kartą", Type.OUTFLOW);
    }

    private static GroupSummary group(GroupKey key, String bankCategory, String classificationWord,
                                      boolean selfTransfer) {
        return new GroupSummary(key, key.value().endsWith("INFLOW") ? Type.INFLOW : Type.OUTFLOW, 3,
                Money.of(new BigDecimal("21.99"), "PLN"), List.of("a", "b", "c"), "ŻABKA",
                bankCategory, classificationWord, selfTransfer, 0.25);
    }
}
