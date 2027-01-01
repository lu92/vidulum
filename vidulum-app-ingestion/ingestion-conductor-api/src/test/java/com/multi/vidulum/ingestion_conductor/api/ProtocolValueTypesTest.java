package com.multi.vidulum.ingestion_conductor.api;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.value.CategoryEntry;
import com.multi.vidulum.ingestion_conductor.api.value.CategoryPlan;
import com.multi.vidulum.ingestion_conductor.api.value.CategorySnapshot;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.MappingAction;
import com.multi.vidulum.ingestion_conductor.api.value.Option;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

@DisplayName("The protocol's value types enforce what they promise")
class ProtocolValueTypesTest {

    private static final CategoryName ROZRYWKA = new CategoryName("Rozrywka");
    private static final CategoryName SUBSKRYPCJE = new CategoryName("Subskrypcje");

    /**
     * The order of a plan is the contract: {@code CashFlow.apply(CategoryCreatedEvent)} throws when
     * the parent is not there yet, and the module this replaces swallows that failure.
     */
    @Test
    void aValidatedPlanRefusesChildBeforeParent() {
        CategoryPlan wrongWay = CategoryPlan.empty()
                .plus(SUBSKRYPCJE, ROZRYWKA, Type.OUTFLOW)
                .plus(ROZRYWKA, null, Type.OUTFLOW);

        assertThatThrownBy(wrongWay::validated)
                .isInstanceOf(CategoryPlan.InvalidCategoryPlanException.class)
                .hasMessageContaining("Subskrypcje")
                .hasMessageContaining("Rozrywka");

        CategoryPlan rightWay = CategoryPlan.empty()
                .plus(ROZRYWKA, null, Type.OUTFLOW)
                .plus(SUBSKRYPCJE, ROZRYWKA, Type.OUTFLOW);

        assertThat(rightWay.validated()).isSameAs(rightWay);
        assertThat(new CategoryPlan.InvalidCategoryPlanException("x").getErrorCode())
                .isEqualTo(ErrorCode.INGESTION_PLAN_INVALID);
    }

    /** A parent the plan does not create is assumed to exist already - only our own must come first. */
    @Test
    void aPlanAcceptsAParentItDoesNotCreateItself() {
        CategoryPlan plan = CategoryPlan.empty().plus(SUBSKRYPCJE, ROZRYWKA, Type.OUTFLOW);

        assertThat(plan.validated().size()).isEqualTo(1);
    }

    @Test
    void aPlanAllowsTheSameNameInBothDirections() {
        CategoryName transfer = new CategoryName("Transfer");
        CategoryPlan plan = CategoryPlan.empty()
                .plus(transfer, null, Type.INFLOW)
                .plus(transfer, null, Type.OUTFLOW);

        assertThat(plan.validated().entries()).hasSize(2);
    }

    @Test
    void categorySnapshotMatchesIgnoringCaseWithinDirection() {
        CategorySnapshot snapshot = new CategorySnapshot(List.of(
                new CategoryEntry(new CategoryName("Zakupy kartą"), ROZRYWKA, Type.OUTFLOW)));

        assertThat(snapshot.findIgnoringCase("zakupy kartą", Type.OUTFLOW)).isPresent();
        assertThat(snapshot.findIgnoringCase("  ZAKUPY KARTĄ ", Type.OUTFLOW)).isPresent();
        assertThat(snapshot.findIgnoringCase("zakupy kartą", Type.INFLOW)).isEmpty();
        assertThat(snapshot.parentOf(new CategoryName("Zakupy kartą"), Type.OUTFLOW)).isEqualTo(ROZRYWKA);
        assertThat(snapshot.contains(new CategoryName("Zakupy kartą"), Type.INFLOW)).isFalse();
    }

    /**
     * The case the javadoc describes and the only test above never asked for.
     *
     * <p>{@code parentOf} promises "null when the category is top-level or unknown" and threw
     * {@code NullPointerException} for the first of those, because it mapped to the parent before
     * {@code findFirst}, and {@code findFirst} refuses a null element. It survived because the test above
     * asks about a subcategory, so the documented path was never taken until the category ladder (R2)
     * became this method's first production caller. <b>A method with one test and no caller is tested
     * for the case its author happened to think of.</b>
     */
    @Test
    void categorySnapshotAnswersNullForATopLevelParentRatherThanThrowing() {
        CategorySnapshot snapshot = new CategorySnapshot(List.of(
                new CategoryEntry(ROZRYWKA, null, Type.OUTFLOW),
                new CategoryEntry(new CategoryName("Zakupy kartą"), ROZRYWKA, Type.OUTFLOW)));

        assertThat(snapshot.parentOf(ROZRYWKA, Type.OUTFLOW)).isNull();
        assertThat(snapshot.parentOf(new CategoryName("Nobody knows this one"), Type.OUTFLOW)).isNull();
        assertThat(snapshot.parentOf(new CategoryName("Zakupy kartą"), Type.OUTFLOW)).isEqualTo(ROZRYWKA);
    }

    /** The invariant to assert instead of absolute group counts, which are only facts after a run. */
    @Test
    void groupSummarySharesSumToOne() {
        List<GroupSummary> groups = new ArrayList<>();
        double[] shares = {0.36, 0.17, 0.12, 0.09, 0.08, 0.07, 0.06, 0.05};
        for (int i = 0; i < shares.length; i++) {
            groups.add(new GroupSummary(new GroupKey("MERCHANT|M" + i + "|Zakupy|OUTFLOW"),
                    Type.OUTFLOW, 3, Money.of(new BigDecimal("100.00"), "PLN"),
                    List.of("a", "b", "c"), "M" + i, "Zakupy", null, false, shares[i]));
        }

        double total = groups.stream().mapToDouble(GroupSummary::valueShare).sum();

        assertThat(total).isCloseTo(1.0, within(1e-9));
    }

    /** One structure for one decision, whoever proposed it - not three vocabularies. */
    @Test
    void optionIsTheSameShapeForEverySource() {
        Option fromModel = new Option(MappingAction.CREATE_SUBCATEGORY, SUBSKRYPCJE, ROZRYWKA,
                Type.OUTFLOW, 82, ResolutionSource.AI, "looks like a subscription");
        Option fromMemory = new Option(MappingAction.MAP_TO_EXISTING, SUBSKRYPCJE, ROZRYWKA,
                Type.OUTFLOW, 100, ResolutionSource.PATTERN, "learned earlier");
        Option fromPerson = new Option(MappingAction.CREATE_NEW, SUBSKRYPCJE, ROZRYWKA,
                Type.OUTFLOW, 100, ResolutionSource.USER, "owner said so");

        assertThat(List.of(fromModel, fromMemory, fromPerson)).allSatisfy(option -> {
            assertThat(option.category()).isNotNull();
            assertThat(option.action()).isNotNull();
            assertThat(option.source()).isNotNull();
            assertThat(option.type()).isNotNull();
        });
        assertThat(fromModel).hasSameClassAs(fromPerson);
    }

    /** The distinction the whole retry policy rests on. */
    @Test
    void aRejectedFailureIsNeverRetryable() {
        Failure retryable = Failure.retryable(ErrorCode.CASHFLOW_CLOSED, "closed", IngestionStep.IMPORT);

        assertThatThrownBy(() -> new StepReply("S1", "step-1", IngestionStep.IMPORT, "c1",
                StepStatus.REJECTED, null, retryable, Instant.EPOCH))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be retryable");

        StepReply viaFactory = StepReply.rejected("S1", "step-1", IngestionStep.IMPORT, "c1",
                retryable, Instant.EPOCH);
        assertThat(viaFactory.failure().retryable()).isFalse();
    }

    @Test
    void aReplyCannotCarryBothAnOutcomeAndAFailure() {
        assertThatThrownBy(() -> new StepReply("S1", "s", IngestionStep.MARK_IMPORTED, "c",
                StepStatus.SUCCEEDED, new ImportMarked(1),
                Failure.permanent(ErrorCode.INGESTION_STEP_FAILED, "x", IngestionStep.MARK_IMPORTED),
                Instant.EPOCH))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new StepReply("S1", "s", IngestionStep.MARK_IMPORTED, "c",
                StepStatus.FAILED, new ImportMarked(1), null, Instant.EPOCH))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anOutcomeBelongsToTheStepThatProducedIt() {
        assertThat(StepOutcomes.matches(IngestionStep.MARK_IMPORTED, new ImportMarked(1))).isTrue();
        assertThat(StepOutcomes.matches(IngestionStep.IMPORT, new ImportProgress(50, 0, 402))).isTrue();
        assertThat(StepOutcomes.matches(IngestionStep.VALIDATE, new ImportMarked(1))).isFalse();
        assertThat(StepOutcomes.matches(IngestionStep.PARSE, new ImportMarked(1))).isFalse();
    }
}
