package com.multi.vidulum.ingestion_cashflow_writer.app;

import com.multi.vidulum.cashflow.api.CashFlowModuleApi;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.cashflow.api.error.CategoryAlreadyExistsException;
import com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_conductor.api.CategoriesProvisioned;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.StepStatus;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategories;
import com.multi.vidulum.ingestion_conductor.api.value.CategoryPlan;
import com.multi.vidulum.ingestion_conductor.api.value.TypedCategory;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Creating the categories an import needs, and failing loudly when one will not be created.
 *
 * <p>The module being replaced does this inside {@code start_import} and swallows the failure with
 * {@code catch (Exception) { log.warn; processed++; }}, after which every row of that category fails
 * one by one in the next phase - one failure reported as N, and the job still ends
 * {@code COMPLETED}. Most of what follows is that defect, written down as expectations.
 */
@DisplayName("Categories are created parents first, and a failure stops the import before it starts")
class ProvisionCategoriesComponentTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    private static final CashFlowId CASH_FLOW = CashFlowId.of("CF10000001");
    private static final CategoryName ROZRYWKA = new CategoryName("Rozrywka");
    private static final CategoryName SUBSKRYPCJE = new CategoryName("Subskrypcje");

    private CountingCashFlowApi cashFlowApi;
    private ProvisionCategoriesService service;

    @BeforeEach
    void setUp() {
        cashFlowApi = new CountingCashFlowApi();
        service = new ProvisionCategoriesService(cashFlowApi, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void shouldCreateParentsBeforeChildren() {
        StepReply reply = service.provision(instruction(CategoryPlan.empty()
                .plus(ROZRYWKA, null, Type.OUTFLOW)
                .plus(SUBSKRYPCJE, ROZRYWKA, Type.OUTFLOW)));

        assertThat(cashFlowApi.created)
                .withFailMessage("apply(CategoryCreatedEvent) throws without the parent, so the order "
                        + "is the contract")
                .containsExactly("Rozrywka", "Subskrypcje");
        assertThat(reply.status()).isEqualTo(StepStatus.SUCCEEDED);
    }

    /** Nothing is created at all - a plan that cannot be carried out should cost nothing. */
    @Test
    void shouldRefusePlanWithChildBeforeParent() {
        StepReply reply = service.provision(instruction(CategoryPlan.empty()
                .plus(SUBSKRYPCJE, ROZRYWKA, Type.OUTFLOW)
                .plus(ROZRYWKA, null, Type.OUTFLOW)));

        assertThat(reply.status()).isEqualTo(StepStatus.FAILED);
        assertThat(reply.failure().code()).isEqualTo(ErrorCode.INGESTION_PLAN_INVALID);
        assertThat(reply.failure().retryable())
                .withFailMessage("a plan in the wrong order will be in the wrong order next time too")
                .isFalse();
        assertThat(cashFlowApi.created)
                .withFailMessage("half a category tree is worse than none")
                .isEmpty();
    }

    @Test
    void shouldPassIsImportTrue() {
        service.provision(instruction(CategoryPlan.empty().plus(ROZRYWKA, null, Type.OUTFLOW)));

        assertThat(cashFlowApi.importFlags)
                .withFailMessage("the flag is an argument, not something baked into a URL")
                .containsExactly(true);
    }

    /** A category the owner made earlier is a category the import can use. */
    @Test
    void shouldTreatAlreadyExistingAsExisted() {
        cashFlowApi.alreadyExisting.add("Subskrypcje");
        cashFlowApi.alreadyExisting.add("Transport");

        StepReply reply = service.provision(instruction(CategoryPlan.empty()
                .plus(ROZRYWKA, null, Type.OUTFLOW)
                .plus(SUBSKRYPCJE, ROZRYWKA, Type.OUTFLOW)
                .plus(new CategoryName("Transport"), null, Type.OUTFLOW)));

        assertThat(reply.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(reply.outcome()).isInstanceOfSatisfying(CategoriesProvisioned.class, provisioned -> {
            assertThat(provisioned.created()).extracting(category -> category.name().name())
                    .containsExactly("Rozrywka");
            assertThat(provisioned.existed()).extracting(category -> category.name().name())
                    .containsExactly("Subskrypcje", "Transport");
        });
    }

    @Test
    void shouldFailWhenCategoryCreationBreaksForAnyOtherReason() {
        cashFlowApi.breakOn = "Subskrypcje";

        StepReply reply = service.provision(instruction(CategoryPlan.empty()
                .plus(ROZRYWKA, null, Type.OUTFLOW)
                .plus(SUBSKRYPCJE, ROZRYWKA, Type.OUTFLOW)));

        assertThat(reply.status()).isEqualTo(StepStatus.FAILED);
        assertThat(reply.failure().message())
                .withFailMessage("the failure names the category, so the screen can too")
                .contains("Subskrypcje");
        assertThat(reply.failure().retryable())
                .withFailMessage("a lost connection is worth another attempt")
                .isTrue();
    }

    /** The exact behaviour the swallowed catch produces, asserted as not happening. */
    @Test
    void shouldNotSwallowFailureAndContinue() {
        cashFlowApi.breakOn = "Rozrywka";

        service.provision(instruction(CategoryPlan.empty()
                .plus(ROZRYWKA, null, Type.OUTFLOW)
                .plus(new CategoryName("Transport"), null, Type.OUTFLOW)
                .plus(new CategoryName("Jedzenie"), null, Type.OUTFLOW)));

        assertThat(cashFlowApi.attempted)
                .withFailMessage("carrying on is what turns one failure into N")
                .containsExactly("Rozrywka");
    }

    /** Compensation deletes what this list names, so it has to name what really came into being. */
    @Test
    void shouldReportCreatedNamesForCompensation() {
        cashFlowApi.breakOn = "Jedzenie";

        StepReply reply = service.provision(instruction(CategoryPlan.empty()
                .plus(ROZRYWKA, null, Type.OUTFLOW)
                .plus(new CategoryName("Transport"), null, Type.OUTFLOW)
                .plus(new CategoryName("Jedzenie"), null, Type.OUTFLOW)));

        assertThat(reply.status()).isEqualTo(StepStatus.FAILED);
        assertThat(reply.outcome())
                .withFailMessage("a failed reply carries no outcome - what was created is read from "
                        + "the session's compensations, which earlier replies filled in")
                .isNull();
        assertThat(cashFlowApi.created).containsExactly("Rozrywka", "Transport");
    }

    @Test
    void shouldSucceedOnEmptyPlan() {
        StepReply reply = service.provision(instruction(CategoryPlan.empty()));

        assertThat(reply.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(cashFlowApi.attempted).isEmpty();
        assertThat(reply.outcome()).isInstanceOfSatisfying(CategoriesProvisioned.class, provisioned -> {
            assertThat(provisioned.created()).isEmpty();
            assertThat(provisioned.existed()).isEmpty();
        });
    }

    @Test
    void shouldSucceedOnANullPlan() {
        assertThat(service.provision(instruction(null)).status()).isEqualTo(StepStatus.SUCCEEDED);
    }

    /** The reply has to be recognisable as this attempt's, or the conductor ignores it as stale. */
    @Test
    void shouldCarryTheStepIdTheConductorExpects() {
        StepReply reply = service.provision(new ProvisionCategories("ING-7f3a9c21",
                "ING-7f3a9c21:PROVISION_CATEGORIES:1", 2, CASH_FLOW, CategoryPlan.empty()));

        assertThat(reply.instructionId()).isEqualTo("ING-7f3a9c21:PROVISION_CATEGORIES:1");
        assertThat(reply.stepId()).isEqualTo("ING-7f3a9c21:PROVISION_CATEGORIES:1#2");
        assertThat(reply.step()).isEqualTo(IngestionStep.PROVISION_CATEGORIES);
        assertThat(reply.occurredAt()).isEqualTo(NOW);
    }

    @Test
    void shouldKeepBothDirectionsOfOneName() {
        CategoryName transfer = new CategoryName("Transfer");

        StepReply reply = service.provision(instruction(CategoryPlan.empty()
                .plus(transfer, null, Type.INFLOW)
                .plus(transfer, null, Type.OUTFLOW)));

        assertThat(reply.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(reply.outcome()).isInstanceOfSatisfying(CategoriesProvisioned.class, provisioned ->
                assertThat(provisioned.created()).containsExactly(
                        new TypedCategory(transfer, Type.INFLOW),
                        new TypedCategory(transfer, Type.OUTFLOW)));
    }

    private static ProvisionCategories instruction(CategoryPlan plan) {
        return new ProvisionCategories("ING-7f3a9c21",
                "ING-7f3a9c21:PROVISION_CATEGORIES:1", 1, CASH_FLOW, plan);
    }

    /**
     * Counts what it was asked to create, and refuses everything else.
     *
     * <p>The six methods that throw are the ones this module may not call here; a double that is loud
     * about them is the cheapest way to notice if that ever changes before task T2 checks it.
     */
    private static final class CountingCashFlowApi implements CashFlowModuleApi {

        private final List<String> attempted = new ArrayList<>();
        private final List<String> created = new ArrayList<>();
        private final List<Boolean> importFlags = new ArrayList<>();
        private final List<String> alreadyExisting = new ArrayList<>();
        private String breakOn;

        @Override
        public void createCategory(CashFlowId cashFlowId, CategoryName categoryName,
                                   CategoryName parentCategoryName, Type type, boolean isImport) {
            attempted.add(categoryName.name());
            if (categoryName.name().equals(breakOn)) {
                throw new IllegalStateException("the database was not there");
            }
            if (alreadyExisting.contains(categoryName.name())) {
                throw new CategoryAlreadyExistsException(categoryName);
            }
            created.add(categoryName.name());
            importFlags.add(isImport);
        }

        @Override
        public CashFlowSkeletonView skeletonOf(CashFlowId cashFlowId) {
            throw new UnsupportedOperationException("provisioning does not read the skeleton");
        }

        @Override
        public boolean exists(CashFlowId cashFlowId) {
            throw new UnsupportedOperationException("the conductor asks this, not the writer");
        }

        @Override
        public CashChangeId importHistorical(CashFlowId cashFlowId,
                com.multi.vidulum.cashflow.api.HistoricalCashChange change) {
            throw new UnsupportedOperationException("that is the IMPORT step, task Z2");
        }

        @Override
        public List<CashChangeId> appendExpected(CashFlowId cashFlowId, String sourceRuleId,
                List<com.multi.vidulum.cashflow.api.ExpectedCashChange> changes) {
            throw new UnsupportedOperationException("not ingestion's business");
        }

        @Override
        public com.multi.vidulum.cashflow.api.DeletedExpectedCashChanges deleteExpected(
                CashFlowId cashFlowId, String sourceRuleId, List<CashChangeId> cashChangeIds) {
            throw new UnsupportedOperationException("not ingestion's business");
        }

        @Override
        public com.multi.vidulum.cashflow.api.CashChangeCountsByStatus countCashChangesByStatus(
                CashFlowId cashFlowId, String sourceRuleId) {
            throw new UnsupportedOperationException("not ingestion's business");
        }

        @Override
        public com.multi.vidulum.cashflow.api.RollbackResult rollbackImport(CashFlowId cashFlowId,
                                                                           boolean deleteCategories) {
            throw new UnsupportedOperationException("that is the UNIMPORT step");
        }

        @Override
        public com.multi.vidulum.cashflow.api.view.ImportedTransactions alreadyImported(
                CashFlowId cashFlowId) {
            throw new UnsupportedOperationException("staging asks this");
        }
    }
}
