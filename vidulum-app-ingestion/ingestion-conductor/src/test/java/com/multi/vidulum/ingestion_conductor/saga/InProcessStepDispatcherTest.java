package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_conductor.api.StepCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ApplyResolutionCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ClassifyGroupsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.CompensateImportCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ConfirmBalanceCommand;
import com.multi.vidulum.ingestion_conductor.api.command.DiscardRowsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ForgetLearnedCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ImportRowsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.LearnDecisionsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.MarkImportedCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ProvisionCategoriesCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ResolveCategoriesCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ValidateRowsCommand;
import com.multi.vidulum.ingestion_conductor.api.handler.ApplyResolutionHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ClassifyGroupsHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.CompensateImportHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ConfirmBalanceHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.DiscardRowsHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ForgetLearnedHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ImportRowsHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.LearnDecisionsHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.MarkImportedHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ProvisionCategoriesHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ResolveCategoriesHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ValidateRowsHandler;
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
 * Every command reaches its own socket, and an absent worker fails loudly.
 *
 * <p>A dispatch that silently does nothing is the exact shape of defect this design exists to remove -
 * the module it replaces emits six events to a topic with no consumer at all and nobody notices.
 */
@DisplayName("The local dispatcher routes every command and never swallows one")
class InProcessStepDispatcherTest {

    private static final String SESSION = "ING-7f3a9c21";
    private static final CashFlowId CASH_FLOW = CashFlowId.of("CF10000001");

    private final List<IngestionStep> received = new ArrayList<>();

    @ParameterizedTest(name = "{0}")
    @MethodSource("everyCommand")
    void shouldRouteEveryCommandToItsHandler(IngestionStep step, StepCommand command) {
        StepDispatcher dispatcher = dispatcherWithEveryHandler();

        dispatcher.dispatch(command);

        assertThat(received)
                .withFailMessage("%s reached %s", step, received)
                .containsExactly(step);
    }

    /**
     * The family is built one module at a time, so a worker that is not on the classpath yet is a
     * legitimate state - but a command for it must not disappear.
     */
    @Test
    void shouldFailLoudlyWhenNoWorkerAnswersTheStep() {
        StepDispatcher dispatcher = new InProcessStepDispatcher(
                none(), none(), none(), none(), none(), none(),
                none(), none(), none(), none(), none(), none());

        assertThatThrownBy(() -> dispatcher.dispatch(new DiscardRowsCommand(SESSION, "cmd", 1)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DISCARD_ROWS")
                .hasMessageContaining(SESSION);
    }

    @Test
    void shouldNameItselfTheLocalTransport() {
        assertThat(dispatcherWithEveryHandler().transport()).isEqualTo("in-process");
    }

    /** Twelve commands, twelve routes - PARSE has neither, because the conductor does it itself. */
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
                args(IngestionStep.VALIDATE, new ValidateRowsCommand(SESSION, "c", 1, CASH_FLOW,
                        UserId.of("U10000001"), null, null, OwnedAccounts.none(), 0, 1, List.of())),
                args(IngestionStep.RESOLVE, new ResolveCategoriesCommand(SESSION, "c", 1, CASH_FLOW,
                        1, List.of(), CategorySnapshot.empty(), List.of())),
                args(IngestionStep.CLASSIFY, new ClassifyGroupsCommand(SESSION, "c", 1, CASH_FLOW,
                        "pl", List.of(), CategorySnapshot.empty())),
                args(IngestionStep.LEARN, new LearnDecisionsCommand(SESSION, "c", 1, CASH_FLOW,
                        List.of())),
                args(IngestionStep.APPLY_RESOLUTION, new ApplyResolutionCommand(SESSION, "c", 1,
                        Map.of())),
                args(IngestionStep.PROVISION_CATEGORIES, new ProvisionCategoriesCommand(SESSION, "c",
                        1, CASH_FLOW, null)),
                args(IngestionStep.IMPORT, new ImportRowsCommand(SESSION, "c", 1, CASH_FLOW, 100, 50)),
                args(IngestionStep.MARK_IMPORTED, new MarkImportedCommand(SESSION, "c", 1, List.of())),
                args(IngestionStep.CONFIRM_BALANCE, new ConfirmBalanceCommand(SESSION, "c", 1,
                        CASH_FLOW, LocalDate.parse("2025-12-31"), null, null, false)),
                args(IngestionStep.UNIMPORT, new CompensateImportCommand(SESSION, "c", 1, CASH_FLOW,
                        List.of(), List.of())),
                args(IngestionStep.UNLEARN, new ForgetLearnedCommand(SESSION, "c", 1, CASH_FLOW,
                        List.of(), List.of())),
                args(IngestionStep.DISCARD_ROWS, new DiscardRowsCommand(SESSION, "c", 1)));
    }

    private static org.junit.jupiter.params.provider.Arguments args(IngestionStep step,
                                                                    StepCommand command) {
        return org.junit.jupiter.params.provider.Arguments.of(step, command);
    }

    private StepDispatcher dispatcherWithEveryHandler() {
        ValidateRowsHandler validate = command -> received.add(IngestionStep.VALIDATE);
        ResolveCategoriesHandler resolve = command -> received.add(IngestionStep.RESOLVE);
        ClassifyGroupsHandler classify = command -> received.add(IngestionStep.CLASSIFY);
        LearnDecisionsHandler learn = command -> received.add(IngestionStep.LEARN);
        ApplyResolutionHandler apply = command -> received.add(IngestionStep.APPLY_RESOLUTION);
        ProvisionCategoriesHandler provision = command -> received.add(IngestionStep.PROVISION_CATEGORIES);
        ImportRowsHandler importRows = command -> received.add(IngestionStep.IMPORT);
        MarkImportedHandler mark = command -> received.add(IngestionStep.MARK_IMPORTED);
        ConfirmBalanceHandler confirm = command -> received.add(IngestionStep.CONFIRM_BALANCE);
        CompensateImportHandler unimport = command -> received.add(IngestionStep.UNIMPORT);
        ForgetLearnedHandler unlearn = command -> received.add(IngestionStep.UNLEARN);
        DiscardRowsHandler discard = command -> received.add(IngestionStep.DISCARD_ROWS);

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
