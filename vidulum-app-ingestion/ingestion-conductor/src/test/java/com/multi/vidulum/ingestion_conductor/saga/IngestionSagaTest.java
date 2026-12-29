package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.ingestion_conductor.api.saga.confirm_balance.ConfirmBalance;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.CategoriesResolved;
import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.GroupsClassified;
import com.multi.vidulum.ingestion_conductor.api.ImportMarked;
import com.multi.vidulum.ingestion_conductor.api.ImportProgress;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_conductor.api.ResolutionApplied;
import com.multi.vidulum.ingestion_conductor.api.RowsImported;
import com.multi.vidulum.ingestion_conductor.api.RowsValidated;
import com.multi.vidulum.ingestion_conductor.api.StepOutcome;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.StepStatus;
import com.multi.vidulum.ingestion_conductor.api.CategoriesProvisioned;
import com.multi.vidulum.ingestion_conductor.api.DecisionsLearned;
import com.multi.vidulum.ingestion_conductor.api.saga.apply_resolution.ApplyResolution;
import com.multi.vidulum.ingestion_conductor.api.saga.classify_groups.ClassifyGroups;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRows;
import com.multi.vidulum.ingestion_conductor.api.saga.mark_imported.MarkImported;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRows;
import com.multi.vidulum.ingestion_conductor.api.value.BalanceSource;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;
import com.multi.vidulum.ingestion_conductor.api.value.Suggestion;
import com.multi.vidulum.ingestion_conductor.domain.AutonomyPolicy;
import com.multi.vidulum.ingestion_conductor.domain.Compensations;
import com.multi.vidulum.ingestion_conductor.domain.GroupRecord;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.ingestion_conductor.domain.RowCounters;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The transition table, as a test.
 *
 * <p>Every case here is a row of "given this phase and this reply, do that" - which is the whole point
 * of the saga being a pure function. The module this replaces has the same decisions spread across
 * three state machines and a 763-line handler, and they can only be exercised with a container.
 */
@DisplayName("The saga decides the next step and nothing else")
class IngestionSagaTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    private static final String SESSION = "ING-7f3a9c21";

    private final IngestionSaga saga = new IngestionSaga();

    // ————————————————————————————————————————————————————— the forward path

    @Test
    void shouldDispatchValidateAfterParse() {
        IngestionSessionEntity session = session(IngestionPhase.PARSED);

        NextAction action = saga.start(session, List.of(), OwnedAccounts.none(), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                assertThat(dispatch.instruction()).isInstanceOf(ValidateRows.class));
    }

    @Test
    void shouldDispatchResolvePassOneAfterValidate() {
        IngestionSessionEntity session = running(IngestionPhase.VALIDATED, IngestionStep.VALIDATE, 1, 1);

        NextAction action = saga.next(session, succeeded(session, IngestionStep.VALIDATE, 1, 1,
                new RowsValidated(402, 381, 15, 6, List.of(), List.of(), List.of())), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                assertThat(dispatch.instruction()).isInstanceOfSatisfying(ResolveCategories.class,
                        resolve -> {
                            assertThat(resolve.pass()).isEqualTo(1);
                            assertThat(resolve.suggestions())
                                    .withFailMessage("the first pass is the free ladder")
                                    .isEmpty();
                        }));
    }

    /** The saving: when the free ladder settled everything, the model is never asked at all. */
    @Test
    void shouldSkipClassifyWhenNothingIsOpen() {
        IngestionSessionEntity session = running(IngestionPhase.RESOLVED, IngestionStep.RESOLVE, 1, 1);

        NextAction action = saga.next(session, succeeded(session, IngestionStep.RESOLVE, 1, 1,
                new CategoriesResolved(java.util.Map.of(), List.of(), null)), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                assertThat(dispatch.instruction()).isInstanceOf(ApplyResolution.class));
    }

    @Test
    void shouldDispatchClassifyOnlyForOpenGroups() {
        IngestionSessionEntity session = running(IngestionPhase.RESOLVED, IngestionStep.RESOLVE, 1, 1);
        List<GroupSummary> open = openGroups(29);

        NextAction action = saga.next(session, succeeded(session, IngestionStep.RESOLVE, 1, 1,
                new CategoriesResolved(java.util.Map.of(), open, null)), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                assertThat(dispatch.instruction()).isInstanceOfSatisfying(ClassifyGroups.class,
                        classify -> assertThat(classify.openGroups())
                                .withFailMessage("the model is asked about the open groups and no others")
                                .hasSize(29)));
    }

    @Test
    void shouldDispatchResolvePassTwoAfterClassify() {
        IngestionSessionEntity session = session(IngestionPhase.CLASSIFIED);
        // The first pass has to be finished, or it - and not CLASSIFY - is the step still running.
        session.beginStep("resolve-1", IngestionStep.RESOLVE, 1, "c", NOW, NOW.plusSeconds(60));
        session.finishStep("resolve-1", StepStatus.SUCCEEDED, "r", null, NOW);
        session.beginStep(IngestionSaga.stepId(session, IngestionStep.CLASSIFY, 1, 1),
                IngestionStep.CLASSIFY, 1,
                IngestionSaga.instructionId(session, IngestionStep.CLASSIFY, 1), NOW, NOW.plusSeconds(300));

        NextAction action = saga.next(session, succeeded(session, IngestionStep.CLASSIFY, 1, 1,
                new GroupsClassified(suggestions(29), 29)), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                assertThat(dispatch.instruction()).isInstanceOfSatisfying(ResolveCategories.class,
                        resolve -> {
                            assertThat(resolve.pass()).isEqualTo(2);
                            assertThat(resolve.suggestions()).hasSize(29);
                        }));
    }

    /** A failed classifier must not cost the import - the ladder simply carries on without it. */
    @Test
    void shouldSkipClassifyWhenItAlreadyFailed() {
        IngestionSessionEntity session = running(IngestionPhase.CLASSIFIED, IngestionStep.CLASSIFY, 1,
                StepFailurePolicy.DEFAULT_MAX_ATTEMPTS);

        NextAction action = saga.next(session, failed(session, IngestionStep.CLASSIFY, 1,
                StepFailurePolicy.DEFAULT_MAX_ATTEMPTS,
                Failure.retryable(ErrorCode.INGESTION_STEP_FAILED, "model timed out",
                        IngestionStep.CLASSIFY)), NOW);

        assertThat(action)
                .withFailMessage("a dead classifier must not fail the whole session")
                .isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                        assertThat(dispatch.instruction()).isInstanceOfSatisfying(
                                ResolveCategories.class, resolve -> {
                                    assertThat(resolve.pass()).isEqualTo(2);
                                    assertThat(resolve.suggestions()).isEmpty();
                                }));
    }

    @Test
    void shouldDispatchProvisionBeforeImport() {
        IngestionSessionEntity session = running(IngestionPhase.RESOLVED,
                IngestionStep.APPLY_RESOLUTION, 1, 1);

        NextAction action = saga.next(session, succeeded(session, IngestionStep.APPLY_RESOLUTION, 1, 1,
                new ResolutionApplied(381, 0)), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                assertThat(dispatch.instruction()).isInstanceOf(ProvisionCategories.class));
    }

    @Test
    void shouldDispatchImportAfterProvisioning() {
        IngestionSessionEntity session = running(IngestionPhase.PROVISIONING_CATEGORIES,
                IngestionStep.PROVISION_CATEGORIES, 1, 1);

        NextAction action = saga.next(session, succeeded(session, IngestionStep.PROVISION_CATEGORIES,
                1, 1, CategoriesProvisioned.nothingToDo()), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                assertThat(dispatch.instruction()).isInstanceOf(ImportRows.class));
    }

    @Test
    void shouldDispatchMarkImportedAfterImport() {
        IngestionSessionEntity session = running(IngestionPhase.IMPORTING, IngestionStep.IMPORT, 1, 1);

        NextAction action = saga.next(session, succeeded(session, IngestionStep.IMPORT, 1, 1,
                new RowsImported(List.of(new ImportedPair("r1", BankTransactionId.of("FBC075"),
                        CashChangeId.of("CC1000000001"))), List.of())), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                assertThat(dispatch.instruction()).isInstanceOfSatisfying(MarkImported.class,
                        mark -> assertThat(mark.pairs()).hasSize(1)));
    }

    /** Remembering comes before applying - that is what makes the second statement ask nothing. */
    @Test
    void shouldDispatchLearnBeforeApplyingResolution() {
        IngestionSessionEntity session = running(IngestionPhase.RESOLVED, IngestionStep.LEARN, 1, 1);

        NextAction action = saga.next(session, succeeded(session, IngestionStep.LEARN, 1, 1,
                new DecisionsLearned(List.of("m1"), List.of("p1"))), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                assertThat(dispatch.instruction()).isInstanceOf(ApplyResolution.class));
    }

    // ————————————————————————————————————————————————————— asking, or not

    @Test
    void shouldAskWhenOpenGroupsRemainAfterPassTwo() {
        IngestionSessionEntity session = afterSecondPass(AutonomyPolicy.recommended(), 8);

        NextAction action = saga.next(session, succeeded(session, IngestionStep.RESOLVE, 2, 1,
                new CategoriesResolved(java.util.Map.of(), openGroups(8), null)), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Ask.class, ask -> {
            assertThat(ask.requests()).hasSize(5);
            assertThat(ask.autoResolved()).hasSize(3);
            assertThat(ask.requests()).allSatisfy(request ->
                    assertThat(request.autoResolveAt())
                            .withFailMessage("an unanswered question applies its recommendation; "
                                    + "it does not delete the upload")
                            .isEqualTo(NOW.plus(Duration.ofHours(24))));
        });
    }

    @Test
    void shouldNeverAskInAutopilot() {
        IngestionSessionEntity session = afterSecondPass(AutonomyPolicy.autopilot(), 8);

        NextAction action = saga.next(session, succeeded(session, IngestionStep.RESOLVE, 2, 1,
                new CategoriesResolved(java.util.Map.of(), openGroups(8), null)), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                assertThat(dispatch.instruction()).isInstanceOf(ApplyResolution.class));
        assertThat(session.getDecisions()).isEmpty();
    }

    @Test
    void shouldAskAboutEverythingInReviewAll() {
        AutonomyPolicy reviewAll = new AutonomyPolicy(AutonomyPolicy.AutonomyLevel.REVIEW_ALL,
                90, 50, 0.90, 7, Duration.ofHours(24), AutonomyPolicy.Fallback.UNCATEGORIZED, true);
        IngestionSessionEntity session = afterSecondPass(reviewAll, 8);

        NextAction action = saga.next(session, succeeded(session, IngestionStep.RESOLVE, 2, 1,
                new CategoriesResolved(java.util.Map.of(), openGroups(8), null)), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Ask.class, ask -> {
            assertThat(ask.requests()).hasSize(8);
            assertThat(ask.autoResolved()).isEmpty();
        });
    }

    // ————————————————————————————————————————————————————— the balance check

    @Test
    void shouldConfirmBalanceWithoutAskingWhenStatementCarriesIt() {
        IngestionSessionEntity session = session(IngestionPhase.IMPORTING).toBuilder()
                .statementBalance(Money.of(new BigDecimal("76047.25"), "PLN"))
                .statementLastOperationDate(LocalDate.parse("2025-12-31"))
                .build();
        session.beginStep(IngestionSaga.stepId(session, IngestionStep.MARK_IMPORTED, 1, 1),
                IngestionStep.MARK_IMPORTED, 1,
                IngestionSaga.instructionId(session, IngestionStep.MARK_IMPORTED, 1), NOW,
                NOW.plusSeconds(300));

        NextAction action = saga.next(session, succeeded(session, IngestionStep.MARK_IMPORTED, 1, 1,
                new ImportMarked(381)), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                assertThat(dispatch.instruction()).isInstanceOfSatisfying(
                        ConfirmBalance.class,
                        confirm -> {
                            assertThat(confirm.source()).isEqualTo(BalanceSource.FROM_STATEMENT);
                            assertThat(confirm.asOf())
                                    .withFailMessage("the question is about the last operation in the "
                                            + "file, never about today")
                                    .isEqualTo(LocalDate.parse("2025-12-31"));
                            assertThat(confirm.createAdjustment())
                                    .withFailMessage("an adjustment needs the owner's consent")
                                    .isFalse();
                        }));
    }

    /**
     * No balance column means no balance step - and <b>no extra phase</b>: the import is finished and
     * the money is in the cash flow, so waiting for a checksum must not look unfinished.
     */
    @Test
    void shouldAskForBalanceOnlyWhenStatementDoesNotCarryIt() {
        IngestionSessionEntity session = running(IngestionPhase.IMPORTING, IngestionStep.MARK_IMPORTED, 1, 1);

        NextAction action = saga.next(session, succeeded(session, IngestionStep.MARK_IMPORTED, 1, 1,
                new ImportMarked(381)), NOW);

        assertThat(action).isEqualTo(new NextAction.Finish(IngestionPhase.IMPORTED));
        assertThat(session.getBalanceCheck()).isNull();
    }

    // ————————————————————————————————————————————————————— endings

    @Test
    void shouldFinishImportedWhenNothingFailed() {
        IngestionSessionEntity session = running(IngestionPhase.IMPORTING, IngestionStep.CONFIRM_BALANCE, 1, 1);
        session.recordCounters(new RowCounters(402, 402, 381, 15, 6, 381, 0, 381, 0), NOW);

        NextAction action = saga.next(session, succeeded(session, IngestionStep.CONFIRM_BALANCE, 1, 1,
                balanceConfirmed()), NOW);

        assertThat(action).isEqualTo(new NextAction.Finish(IngestionPhase.IMPORTED));
    }

    /** A partial import is a result, not a failure: the owner can attest the rest. */
    @Test
    void shouldFinishPartiallyImportedWhenSomeRowsFailed() {
        IngestionSessionEntity session = running(IngestionPhase.IMPORTING, IngestionStep.CONFIRM_BALANCE, 1, 1);
        session.recordCounters(new RowCounters(402, 402, 381, 15, 6, 381, 0, 366, 15), NOW);

        NextAction action = saga.next(session, succeeded(session, IngestionStep.CONFIRM_BALANCE, 1, 1,
                balanceConfirmed()), NOW);

        assertThat(action).isEqualTo(new NextAction.Finish(IngestionPhase.PARTIALLY_IMPORTED));
    }

    // ————————————————————————————————————————————————————— failure

    /** Not allowed is not the same as went wrong: retrying cannot make it allowed. */
    @Test
    void shouldRejectWithoutRetryWhenCashFlowRefuses() {
        IngestionSessionEntity session = running(IngestionPhase.IMPORTING, IngestionStep.IMPORT, 1, 1);

        NextAction action = saga.next(session, StepReply.rejected(SESSION,
                IngestionSaga.stepId(session, IngestionStep.IMPORT, 1, 1), IngestionStep.IMPORT,
                IngestionSaga.instructionId(session, IngestionStep.IMPORT, 1),
                Failure.permanent(ErrorCode.CASHFLOW_CLOSED, "cash flow is closed",
                        IngestionStep.IMPORT), NOW), NOW);

        assertThat(action).isInstanceOf(NextAction.Fail.class);
        assertThat(session.getSteps()).hasSize(1);
    }

    @Test
    void shouldRetryRetryableFailureUntilMaxAttempts() {
        Failure timeout = Failure.retryable(ErrorCode.INGESTION_STEP_FAILED, "timeout",
                IngestionStep.IMPORT);

        for (int attempt = 1; attempt < StepFailurePolicy.DEFAULT_MAX_ATTEMPTS; attempt++) {
            IngestionSessionEntity session = running(IngestionPhase.IMPORTING, IngestionStep.IMPORT,
                    1, attempt);

            NextAction action = saga.next(session, failed(session, IngestionStep.IMPORT, 1, attempt,
                    timeout), NOW);

            int expected = attempt + 1;
            assertThat(action).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                    assertThat(dispatch.instruction().attempt()).isEqualTo(expected));
            assertThat(action).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                    assertThat(dispatch.instruction().instructionId())
                            .withFailMessage("a retry reuses the instructionId - that is what makes a "
                                    + "worker able to recognise it as one")
                            .isEqualTo(IngestionSaga.instructionId(
                                    running(IngestionPhase.IMPORTING, IngestionStep.IMPORT, 1, 1),
                                    IngestionStep.IMPORT, 1)));
        }

        IngestionSessionEntity exhausted = running(IngestionPhase.IMPORTING, IngestionStep.IMPORT, 1,
                StepFailurePolicy.DEFAULT_MAX_ATTEMPTS);
        exhausted.recordCompensations(Compensations.nothingYet()
                .withImported(List.of("CC1000000001"), NOW.plus(Duration.ofHours(1))), NOW);

        NextAction afterLast = saga.next(exhausted, failed(exhausted, IngestionStep.IMPORT, 1,
                StepFailurePolicy.DEFAULT_MAX_ATTEMPTS, timeout), NOW);

        assertThat(afterLast).isInstanceOfSatisfying(NextAction.Compensate.class, compensate -> {
            assertThat(compensate.chain()).isNotEmpty();
            assertThat(compensate.cause()).isEqualTo(timeout);
        });
    }

    /** The failure the module being replaced swallows with {@code catch (Exception) { log.warn; }}. */
    @Test
    void shouldNotImportWhenProvisioningFailed() {
        IngestionSessionEntity session = running(IngestionPhase.PROVISIONING_CATEGORIES,
                IngestionStep.PROVISION_CATEGORIES, 1, StepFailurePolicy.DEFAULT_MAX_ATTEMPTS);
        session.recordCompensations(Compensations.nothingYet()
                .withCreatedCategories(List.of("Rozrywka")), NOW);

        NextAction action = saga.next(session, failed(session, IngestionStep.PROVISION_CATEGORIES, 1,
                StepFailurePolicy.DEFAULT_MAX_ATTEMPTS,
                Failure.permanent(ErrorCode.INGESTION_STEP_FAILED,
                        "category 'Rozrywka' could not be created",
                        IngestionStep.PROVISION_CATEGORIES)), NOW);

        assertThat(action).isInstanceOf(NextAction.Compensate.class);
        assertThat(action).isNotInstanceOf(NextAction.Dispatch.class);
    }

    @Test
    void shouldWalkTheCompensationChainInOrder() {
        IngestionSessionEntity session = running(IngestionPhase.IMPORTED, IngestionStep.UNIMPORT, 1, 1);
        session.recordCompensations(Compensations.nothingYet()
                .withImported(List.of("CC1000000001"), NOW.plus(Duration.ofHours(1)))
                .withLearned(List.of("p1"), List.of()), NOW);

        NextAction afterUnimport = saga.next(session, succeeded(session, IngestionStep.UNIMPORT, 1, 1,
                new com.multi.vidulum.ingestion_conductor.api.ImportCompensated(1, 0)), NOW);
        assertThat(afterUnimport).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                assertThat(dispatch.instruction().step()).isEqualTo(IngestionStep.UNLEARN));

        IngestionSessionEntity unlearning = running(IngestionPhase.IMPORTED, IngestionStep.UNLEARN, 1, 1);
        NextAction afterUnlearn = saga.next(unlearning, succeeded(unlearning, IngestionStep.UNLEARN,
                1, 1, new com.multi.vidulum.ingestion_conductor.api.LearnedForgotten(1, 0)), NOW);
        assertThat(afterUnlearn).isInstanceOfSatisfying(NextAction.Dispatch.class, dispatch ->
                assertThat(dispatch.instruction().step()).isEqualTo(IngestionStep.DISCARD_ROWS));

        IngestionSessionEntity discarding = running(IngestionPhase.IMPORTED, IngestionStep.DISCARD_ROWS, 1, 1);
        NextAction afterDiscard = saga.next(discarding, succeeded(discarding, IngestionStep.DISCARD_ROWS,
                1, 1, new com.multi.vidulum.ingestion_conductor.api.RowsDiscarded(402)), NOW);
        assertThat(afterDiscard).isEqualTo(new NextAction.Finish(IngestionPhase.COMPENSATED));
    }

    // ————————————————————————————————————————————————————— what must be harmless

    @Test
    void shouldIgnoreDuplicateReply() {
        IngestionSessionEntity session = running(IngestionPhase.IMPORTING, IngestionStep.IMPORT, 1, 1);
        StepReply reply = succeeded(session, IngestionStep.IMPORT, 1, 1,
                new RowsImported(List.of(), List.of()));

        saga.next(session, reply, NOW);
        session.finishStep(reply.stepId(), StepStatus.SUCCEEDED, "r", null, NOW);

        assertThat(saga.next(session, reply, NOW))
                .withFailMessage("a broker redelivering is ordinary, not exceptional")
                .isInstanceOf(NextAction.Ignore.class);
    }

    @Test
    void shouldIgnoreReplyForStaleStepId() {
        IngestionSessionEntity session = running(IngestionPhase.RESOLVED, IngestionStep.RESOLVE, 2, 1);

        StepReply fromTheFirstPass = new StepReply(SESSION,
                IngestionSaga.stepId(session, IngestionStep.RESOLVE, 1, 1), IngestionStep.RESOLVE,
                IngestionSaga.instructionId(session, IngestionStep.RESOLVE, 2), StepStatus.SUCCEEDED,
                new CategoriesResolved(java.util.Map.of(), List.of(), null), null, NOW);

        assertThat(saga.next(session, fromTheFirstPass, NOW)).isInstanceOf(NextAction.Ignore.class);
    }

    @Test
    void shouldIgnoreReplyForUnknownSession() {
        StepReply orphan = new StepReply("ING-gone", "step", IngestionStep.IMPORT, "cmd",
                StepStatus.SUCCEEDED, new ImportMarked(0), null, NOW);

        assertThat(saga.next(null, orphan, NOW))
                .isInstanceOfSatisfying(NextAction.Ignore.class, ignore ->
                        assertThat(ignore.reason()).contains("ING-gone"));
    }

    /** Progress is not an ending; the step is still running and there is nothing to decide. */
    @Test
    void shouldIgnoreProgressWithoutEndingTheStep() {
        IngestionSessionEntity session = running(IngestionPhase.IMPORTING, IngestionStep.IMPORT, 1, 1);

        NextAction action = saga.next(session, StepReply.partial(SESSION,
                IngestionSaga.stepId(session, IngestionStep.IMPORT, 1, 1), IngestionStep.IMPORT,
                IngestionSaga.instructionId(session, IngestionStep.IMPORT, 1),
                new ImportProgress(200, 0, 402), NOW), NOW);

        assertThat(action).isInstanceOfSatisfying(NextAction.Ignore.class, ignore ->
                assertThat(ignore.reason()).contains("still running"));
    }

    @Test
    void shouldIgnoreAReplyWhenNoStepIsRunning() {
        IngestionSessionEntity session = session(IngestionPhase.RECEIVED);

        assertThat(saga.next(session, new StepReply(SESSION, "s", IngestionStep.IMPORT, "c",
                StepStatus.SUCCEEDED, new ImportMarked(1), null, NOW), NOW))
                .isInstanceOf(NextAction.Ignore.class);
    }

    @Test
    void shouldRefuseToStartATerminalSession() {
        IngestionSessionEntity session = session(IngestionPhase.COMPENSATED);

        assertThat(saga.start(session, List.of(), OwnedAccounts.none(), NOW)).isInstanceOf(NextAction.Ignore.class);
    }

    /**
     * The test worth ten of the others.
     *
     * <p>Three parallel state machines diverge precisely in the combinations nobody wrote down, so
     * this one walks every phase against every status and demands an answer - any answer, as long as
     * it is not null and not an exception.
     */
    @ParameterizedTest(name = "{0} + {1}")
    @MethodSource("everyPhaseAndStatus")
    void shouldCoverEveryPhaseAndStatusCombination(IngestionPhase phase, StepStatus status,
                                                   IngestionStep step) {
        IngestionSessionEntity session = running(phase, step, 1, 1);
        StepReply reply = switch (status) {
            case SUCCEEDED -> succeeded(session, step, 1, 1, outcomeFor(step));
            case PARTIAL -> StepReply.partial(SESSION,
                    IngestionSaga.stepId(session, step, 1, 1), step,
                    IngestionSaga.instructionId(session, step, 1), new ImportProgress(1, 0, 2), NOW);
            case FAILED -> failed(session, step, 1, 1,
                    Failure.permanent(ErrorCode.INGESTION_STEP_FAILED, "boom", step));
            case REJECTED -> StepReply.rejected(SESSION,
                    IngestionSaga.stepId(session, step, 1, 1), step,
                    IngestionSaga.instructionId(session, step, 1),
                    Failure.permanent(ErrorCode.CASHFLOW_CLOSED, "closed", step), NOW);
        };

        NextAction action = saga.next(session, reply, NOW);

        assertThat(action)
                .withFailMessage("%s + %s on step %s returned nothing", phase, status, step)
                .isNotNull();
    }

    static java.util.stream.Stream<Arguments> everyPhaseAndStatus() {
        List<Arguments> combinations = new ArrayList<>();
        for (IngestionPhase phase : IngestionPhase.values()) {
            for (StepStatus status : StepStatus.values()) {
                for (IngestionStep step : IngestionStep.values()) {
                    if (step.isDispatched()) {
                        combinations.add(Arguments.of(phase, status, step));
                    }
                }
            }
        }
        return combinations.stream();
    }

    // ————————————————————————————————————————————————————— fixtures

    private static StepOutcome outcomeFor(IngestionStep step) {
        return switch (step) {
            case VALIDATE -> new RowsValidated(0, 0, 0, 0, List.of(), List.of(), List.of());
            case RESOLVE -> new CategoriesResolved(java.util.Map.of(), List.of(), null);
            case CLASSIFY -> new GroupsClassified(List.of(), 0);
            case LEARN -> new DecisionsLearned(List.of(), List.of());
            case APPLY_RESOLUTION -> new ResolutionApplied(0, 0);
            case PROVISION_CATEGORIES -> CategoriesProvisioned.nothingToDo();
            case IMPORT -> new RowsImported(List.of(), List.of());
            case MARK_IMPORTED -> new ImportMarked(0);
            case CONFIRM_BALANCE -> balanceConfirmed();
            case UNIMPORT -> new com.multi.vidulum.ingestion_conductor.api.ImportCompensated(0, 0);
            case UNLEARN -> new com.multi.vidulum.ingestion_conductor.api.LearnedForgotten(0, 0);
            case DISCARD_ROWS -> new com.multi.vidulum.ingestion_conductor.api.RowsDiscarded(0);
            case PARSE -> throw new IllegalStateException("PARSE has no outcome");
        };
    }

    private static com.multi.vidulum.ingestion_conductor.api.BalanceConfirmed balanceConfirmed() {
        return new com.multi.vidulum.ingestion_conductor.api.BalanceConfirmed(
                BalanceSource.FROM_STATEMENT, LocalDate.parse("2025-12-31"),
                Money.of(new BigDecimal("76047.25"), "PLN"),
                Money.of(new BigDecimal("76047.25"), "PLN"),
                Money.of(BigDecimal.ZERO, "PLN"), null);
    }

    private static StepReply succeeded(IngestionSessionEntity session, IngestionStep step,
                                       int occurrence, int attempt, StepOutcome outcome) {
        return StepReply.succeeded(SESSION, IngestionSaga.stepId(session, step, occurrence, attempt),
                step, IngestionSaga.instructionId(session, step, occurrence), outcome, NOW);
    }

    private static StepReply failed(IngestionSessionEntity session, IngestionStep step,
                                    int occurrence, int attempt, Failure failure) {
        return StepReply.failed(SESSION, IngestionSaga.stepId(session, step, occurrence, attempt),
                step, IngestionSaga.instructionId(session, step, occurrence), failure, NOW);
    }

    private static IngestionSessionEntity session(IngestionPhase phase) {
        return IngestionSessionEntity.builder()
                .sessionId(SESSION)
                .cashFlowId("CF10000001")
                .ownerId("U10000001")
                .detectedLanguage("pl")
                .phase(phase)
                .policy(AutonomyPolicy.recommended())
                .createdAt(NOW)
                .lastModifiedAt(NOW)
                .build();
    }

    /** A session with one step in flight, which is the precondition of every reply. */
    private static IngestionSessionEntity running(IngestionPhase phase, IngestionStep step,
                                                  int occurrence, int attempt) {
        IngestionSessionEntity session = session(phase);
        session.beginStep(IngestionSaga.stepId(session, step, occurrence, attempt), step, attempt,
                IngestionSaga.instructionId(session, step, occurrence), NOW, NOW.plusSeconds(300));
        return session;
    }

    /** A session whose CLASSIFY has already run, so the next RESOLVE reply is pass two. */
    private static IngestionSessionEntity afterSecondPass(AutonomyPolicy policy, int openCount) {
        IngestionSessionEntity session = IngestionSessionEntity.builder()
                .sessionId(SESSION).cashFlowId("CF10000001").ownerId("U10000001")
                .detectedLanguage("pl").phase(IngestionPhase.RESOLVED).policy(policy)
                .createdAt(NOW).lastModifiedAt(NOW).build();
        session.beginStep("classify", IngestionStep.CLASSIFY, 1, "c", NOW, NOW.plusSeconds(60));
        session.finishStep("classify", StepStatus.SUCCEEDED, "r", null, NOW);
        session.recordGroups(groupRecords(openCount), NOW);
        session.beginStep(IngestionSaga.stepId(session, IngestionStep.RESOLVE, 2, 1),
                IngestionStep.RESOLVE, 1,
                IngestionSaga.instructionId(session, IngestionStep.RESOLVE, 2), NOW, NOW.plusSeconds(300));
        return session;
    }

    /** The specification's own distribution, and the only one in it with real numbers. */
    private static final double[] SHARES = {0.36, 0.17, 0.12, 0.09, 0.08, 0.04, 0.02, 0.01};

    private static List<GroupSummary> openGroups(int count) {
        List<GroupSummary> groups = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            groups.add(new GroupSummary(new GroupKey("MERCHANT|M" + i + "|Zakupy|OUTFLOW"),
                    Type.OUTFLOW, 3, Money.of(new BigDecimal("100.00"), "PLN"),
                    List.of("a", "b", "c"), "M" + i, "Zakupy", null, false,
                    i < SHARES.length ? SHARES[i] : 0.001));
        }
        return groups;
    }

    private static List<GroupRecord> groupRecords(int count) {
        List<GroupRecord> groups = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            groups.add(new GroupRecord("MERCHANT|M" + i + "|Zakupy|OUTFLOW", Type.OUTFLOW, 3,
                    Money.of(new BigDecimal("100.00"), "PLN"), List.of("a", "b", "c"),
                    i < SHARES.length ? SHARES[i] : 0.001,
                    "M" + i, "Zakupy", "MERCHANT", false, null, null, null));
        }
        return groups;
    }

    private static List<Suggestion> suggestions(int count) {
        List<Suggestion> suggestions = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            suggestions.add(new Suggestion(new GroupKey("MERCHANT|M" + i + "|Zakupy|OUTFLOW"),
                    new CategoryName("Zakupy"), null, Type.OUTFLOW, 85, "looks like shopping"));
        }
        return suggestions;
    }
}
