package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.saga.apply_resolution.ApplyResolution;
import com.multi.vidulum.ingestion_conductor.api.saga.classify_groups.ClassifyGroups;
import com.multi.vidulum.ingestion_conductor.api.saga.compensate_import.CompensateImport;
import com.multi.vidulum.ingestion_conductor.api.saga.confirm_balance.ConfirmBalance;
import com.multi.vidulum.ingestion_conductor.api.saga.discard_rows.DiscardRows;
import com.multi.vidulum.ingestion_conductor.api.saga.forget_learned.ForgetLearned;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRows;
import com.multi.vidulum.ingestion_conductor.api.saga.learn_decisions.LearnDecisions;
import com.multi.vidulum.ingestion_conductor.api.saga.mark_imported.MarkImported;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRows;
import com.multi.vidulum.ingestion_conductor.api.saga.apply_resolution.ApplyResolutionHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.classify_groups.ClassifyGroupsHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.compensate_import.CompensateImportHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.confirm_balance.ConfirmBalanceHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.discard_rows.DiscardRowsHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.forget_learned.ForgetLearnedHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRowsHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.learn_decisions.LearnDecisionsHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.mark_imported.MarkImportedHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategoriesHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategoriesHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRowsHandler;
import com.multi.vidulum.ingestion_conductor.api.value.CategorySnapshot;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Every instruction reaches its own socket, and an absent worker fails loudly.
 *
 * <p>A dispatch that silently does nothing is the exact shape of defect this design exists to remove -
 * the module it replaces emits six events to a topic with no consumer at all and nobody notices.
 */
@DisplayName("The local dispatcher routes every instruction and never swallows one")
class InProcessStepDispatcherTest {

    private static final String SESSION = "ING-7f3a9c21";
    private static final CashFlowId CASH_FLOW = CashFlowId.of("CF10000001");

    private final List<IngestionStep> received = new ArrayList<>();

    @ParameterizedTest(name = "{0}")
    @MethodSource("everyCommand")
    void shouldRouteEveryCommandToItsHandler(IngestionStep step, SagaInstruction instruction) {
        StepDispatcher dispatcher = dispatcherWithEveryHandler();

        dispatcher.dispatch(instruction);

        assertThat(received)
                .withFailMessage("%s reached %s", step, received)
                .containsExactly(step);
    }

    /**
     * The family is built one module at a time, so a worker that is not on the classpath yet is a
     * legitimate state - but a instruction for it must not disappear.
     */
    @Test
    void shouldFailLoudlyWhenNoWorkerAnswersTheStep() {
        StepDispatcher dispatcher = new InProcessStepDispatcher(
                none(), none(), none(), none(), none(), none(),
                none(), none(), none(), none(), none(), none());

        assertThatThrownBy(() -> dispatcher.dispatch(new DiscardRows(SESSION, "cmd", 1)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DISCARD_ROWS")
                .hasMessageContaining(SESSION);
    }

    @Test
    void shouldNameItselfTheLocalTransport() {
        assertThat(dispatcherWithEveryHandler().transport()).isEqualTo("in-process");
    }

    /** Twelve instructions, twelve routes - PARSE has neither, because the conductor does it itself. */
    @Test
    void shouldCoverEveryDispatchedStep() {
        List<IngestionStep> dispatched = java.util.Arrays.stream(IngestionStep.values())
                .filter(IngestionStep::isDispatched)
                .toList();

        assertThat(everyCommand().map(arguments -> (IngestionStep) arguments.get()[0]).toList())
                .containsExactlyInAnyOrderElementsOf(dispatched);
    }

    static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> everyCommand() {
        return java.util.stream.Stream.of(
                args(IngestionStep.VALIDATE, new ValidateRows(SESSION, "c", 1, CASH_FLOW,
                        UserId.of("U10000001"), null, null, OwnedAccounts.none(), 0, 1, List.of())),
                args(IngestionStep.RESOLVE, new ResolveCategories(SESSION, "c", 1, CASH_FLOW,
                        1, List.of(), CategorySnapshot.empty(), List.of())),
                args(IngestionStep.CLASSIFY, new ClassifyGroups(SESSION, "c", 1, CASH_FLOW,
                        "pl", List.of(), CategorySnapshot.empty())),
                args(IngestionStep.LEARN, new LearnDecisions(SESSION, "c", 1, CASH_FLOW,
                        List.of())),
                args(IngestionStep.APPLY_RESOLUTION, new ApplyResolution(SESSION, "c", 1,
                        Map.of())),
                args(IngestionStep.PROVISION_CATEGORIES, new ProvisionCategories(SESSION, "c",
                        1, CASH_FLOW, null)),
                args(IngestionStep.IMPORT, new ImportRows(SESSION, "c", 1, CASH_FLOW, 100, 50)),
                args(IngestionStep.MARK_IMPORTED, new MarkImported(SESSION, "c", 1, List.of())),
                args(IngestionStep.CONFIRM_BALANCE, new ConfirmBalance(SESSION, "c", 1,
                        CASH_FLOW, LocalDate.parse("2025-12-31"), null, null, false)),
                args(IngestionStep.UNIMPORT, new CompensateImport(SESSION, "c", 1, CASH_FLOW,
                        List.of(), List.of())),
                args(IngestionStep.UNLEARN, new ForgetLearned(SESSION, "c", 1, CASH_FLOW,
                        List.of(), List.of())),
                args(IngestionStep.DISCARD_ROWS, new DiscardRows(SESSION, "c", 1)));
    }

    private static org.junit.jupiter.params.provider.Arguments args(IngestionStep step,
                                                                    SagaInstruction instruction) {
        return org.junit.jupiter.params.provider.Arguments.of(step, instruction);
    }

    private StepDispatcher dispatcherWithEveryHandler() {
        ValidateRowsHandler validate = instruction -> received.add(IngestionStep.VALIDATE);
        ResolveCategoriesHandler resolve = instruction -> received.add(IngestionStep.RESOLVE);
        ClassifyGroupsHandler classify = instruction -> received.add(IngestionStep.CLASSIFY);
        LearnDecisionsHandler learn = instruction -> received.add(IngestionStep.LEARN);
        ApplyResolutionHandler apply = instruction -> received.add(IngestionStep.APPLY_RESOLUTION);
        ProvisionCategoriesHandler provision = instruction -> received.add(IngestionStep.PROVISION_CATEGORIES);
        ImportRowsHandler importRows = instruction -> received.add(IngestionStep.IMPORT);
        MarkImportedHandler mark = instruction -> received.add(IngestionStep.MARK_IMPORTED);
        ConfirmBalanceHandler confirm = instruction -> received.add(IngestionStep.CONFIRM_BALANCE);
        CompensateImportHandler unimport = instruction -> received.add(IngestionStep.UNIMPORT);
        ForgetLearnedHandler unlearn = instruction -> received.add(IngestionStep.UNLEARN);
        DiscardRowsHandler discard = instruction -> received.add(IngestionStep.DISCARD_ROWS);

        return new InProcessStepDispatcher(provider(validate), provider(resolve), provider(classify),
                provider(learn), provider(apply), provider(provision), provider(importRows),
                provider(mark), provider(confirm), provider(unimport), provider(unlearn),
                provider(discard));
    }

    /** The two {@link ObjectProvider} shapes this test needs: one that has a handler and one that does not. */
    private static <T> ObjectProvider<T> provider(T handler) {
        return new SingleObjectProvider<>(handler);
    }

    private static <T> ObjectProvider<T> none() {
        return new SingleObjectProvider<>(null);
    }

    private record SingleObjectProvider<T>(T handler) implements ObjectProvider<T> {

        @Override
        public T getObject() {
            if (handler == null) {
                throw new IllegalStateException("no handler");
            }
            return handler;
        }

        @Override
        public T getObject(Object... args) {
            return getObject();
        }

        @Override
        public T getIfAvailable() {
            return handler;
        }

        @Override
        public T getIfUnique() {
            return handler;
        }
    }
}
