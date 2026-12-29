package com.multi.vidulum.ingestion_conductor.app.commands.record_step_reply;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.BalanceConfirmed;
import com.multi.vidulum.ingestion_conductor.api.CategoriesProvisioned;
import com.multi.vidulum.ingestion_conductor.api.CategoriesResolved;
import com.multi.vidulum.ingestion_conductor.api.DecisionsLearned;
import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.ImportMarked;
import com.multi.vidulum.ingestion_conductor.api.ImportProgress;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.RowsImported;
import com.multi.vidulum.ingestion_conductor.api.RowsValidated;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.StepOutcome;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.StepStatus;
import com.multi.vidulum.ingestion_conductor.api.value.BalanceSource;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import com.multi.vidulum.ingestion_conductor.api.value.TypedCategory;
import com.multi.vidulum.ingestion_conductor.domain.Fingerprint;
import com.multi.vidulum.ingestion_conductor.domain.AutonomyPolicy;
import com.multi.vidulum.ingestion_conductor.domain.Compensations;
import com.multi.vidulum.ingestion_conductor.domain.GroupRecord;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.ingestion_conductor.domain.RowCounters;
import com.multi.vidulum.ingestion_conductor.saga.StepFailurePolicy;
import com.multi.vidulum.ingestion_conductor.saga.IngestionSaga;
import com.multi.vidulum.ingestion_conductor.saga.StepDispatcher;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRows;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategories;
import com.multi.vidulum.ingestion_conductor.domain.DomainIngestionSessionRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Booking a reply, with the real handler and the real saga.
 *
 * <p>The three cases that have to be <b>harmless</b> are the point of this class: a broker redelivers,
 * a recovery races a late answer, and retention removes a session while a worker is still talking about
 * it. A listener that throws on any of the three stops consuming for everybody.
 */
@DisplayName("A reply is booked once, and three kinds of reply change nothing")
class RecordStepReplyComponentTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    private static final String SESSION = "ING-7f3a9c21";
    private static final CashFlowId CASH_FLOW = CashFlowId.of("CF10000001");

    private InMemorySessions repository;
    private Dispatched dispatcher;
    private RecordStepReplyCommandHandler handler;

    @BeforeEach
    void setUp() {
        repository = new InMemorySessions();
        dispatcher = new Dispatched();
        handler = new RecordStepReplyCommandHandler(repository, new IngestionSaga(), dispatcher,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // ————————————————————————————————————————————————————— the three that must be harmless

    @Test
    void shouldDropAReplyForAnUnknownSessionWithoutThrowing() {
        StepReply orphan = succeeded(IngestionStep.IMPORT, "ING-gone:IMPORT:1#1",
                "ING-gone:IMPORT:1", new ImportMarked(0), "ING-gone");

        handler.handle(new RecordStepReplyCommand(orphan));

        assertThat(repository.saveCount())
                .withFailMessage("a listener that throws here stops consuming for everybody")
                .isZero();
        assertThat(dispatcher.instructions()).isEmpty();
    }

    @Test
    void shouldIgnoreADuplicateReply() {
        IngestionSessionEntity session = running(IngestionStep.VALIDATE, 1, 1);
        StepReply reply = succeeded(IngestionStep.VALIDATE, stepId(session, IngestionStep.VALIDATE, 1, 1),
                instructionId(session, IngestionStep.VALIDATE, 1), validated(), SESSION);

        handler.handle(new RecordStepReplyCommand(reply));
        int afterFirst = dispatcher.instructions().size();
        handler.handle(new RecordStepReplyCommand(reply));

        assertThat(dispatcher.instructions())
                .withFailMessage("a redelivered reply must not dispatch the next step twice")
                .hasSize(afterFirst);
        assertThat(session.getSteps()).hasSize(2);
    }

    /** The instruction id is the same across retries by design, so only the step id can tell them apart. */
    @Test
    void shouldIgnoreAReplyForASupersededAttempt() {
        IngestionSessionEntity session = running(IngestionStep.IMPORT, 1, 2);
        StepReply fromAttemptOne = succeeded(IngestionStep.IMPORT,
                stepId(session, IngestionStep.IMPORT, 1, 1),
                instructionId(session, IngestionStep.IMPORT, 1), new RowsImported(List.of(), List.of()),
                SESSION);

        handler.handle(new RecordStepReplyCommand(fromAttemptOne));

        assertThat(dispatcher.instructions()).isEmpty();
        assertThat(session.currentStep()).hasValueSatisfying(step ->
                assertThat(step.attempt()).isEqualTo(2));
    }

    // ————————————————————————————————————————————————————— booking

    @Test
    void shouldCloseTheStepAndDispatchTheNextOne() {
        IngestionSessionEntity session = running(IngestionStep.VALIDATE, 1, 1);

        handler.handle(new RecordStepReplyCommand(succeeded(IngestionStep.VALIDATE,
                stepId(session, IngestionStep.VALIDATE, 1, 1),
                instructionId(session, IngestionStep.VALIDATE, 1), validated(), SESSION)));

        assertThat(session.getSteps()).hasSize(2);
        assertThat(session.getSteps().getFirst().status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(session.getSteps().getFirst().finishedAt()).isEqualTo(NOW);
        assertThat(dispatcher.instructions()).singleElement()
                .isInstanceOfSatisfying(ResolveCategories.class, resolve ->
                        assertThat(resolve.pass()).isEqualTo(1));
    }

    @Test
    void shouldWriteDownCountersAndGroupsFromValidation() {
        IngestionSessionEntity session = running(IngestionStep.VALIDATE, 1, 1);

        handler.handle(new RecordStepReplyCommand(succeeded(IngestionStep.VALIDATE,
                stepId(session, IngestionStep.VALIDATE, 1, 1),
                instructionId(session, IngestionStep.VALIDATE, 1), validated(), SESSION)));

        assertThat(session.getCounters().total()).isEqualTo(402);
        assertThat(session.getCounters().valid()).isEqualTo(381);
        assertThat(session.getCounters().duplicate()).isEqualTo(15);
        assertThat(session.getCounters().rejected()).isEqualTo(6);
        assertThat(session.getCounters().countersAgree())
                .withFailMessage("the invariant worth asserting instead of absolute numbers")
                .isTrue();
        assertThat(session.getGroups()).hasSize(3)
                .extracting(GroupRecord::groupKey)
                .containsExactly("MERCHANT|A|Zakupy|OUTFLOW", "MERCHANT|B|Zakupy|OUTFLOW",
                        "CLASS|BANK_FEE");
    }

    /** Progress is written down without ending the step - the owner can watch, the saga waits. */
    @Test
    void shouldRecordProgressWithoutClosingTheStep() {
        IngestionSessionEntity session = running(IngestionStep.IMPORT, 1, 1);

        handler.handle(new RecordStepReplyCommand(StepReply.partial(SESSION,
                stepId(session, IngestionStep.IMPORT, 1, 1), IngestionStep.IMPORT,
                instructionId(session, IngestionStep.IMPORT, 1), new ImportProgress(200, 0, 402), NOW)));

        assertThat(session.getCounters().imported()).isEqualTo(200);
        assertThat(session.getSteps()).hasSize(1);
        assertThat(session.getSteps().getFirst().finishedAt())
                .withFailMessage("progress is not an ending")
                .isNull();
        assertThat(dispatcher.instructions()).isEmpty();
    }

    @Test
    void shouldRecordWhatCompensationWouldHaveToUndo() {
        IngestionSessionEntity session = running(IngestionStep.PROVISION_CATEGORIES, 1, 1);

        handler.handle(new RecordStepReplyCommand(succeeded(IngestionStep.PROVISION_CATEGORIES,
                stepId(session, IngestionStep.PROVISION_CATEGORIES, 1, 1),
                instructionId(session, IngestionStep.PROVISION_CATEGORIES, 1),
                new CategoriesProvisioned(
                        List.of(new TypedCategory(new CategoryName("Rozrywka"), Type.OUTFLOW)),
                        List.of()),
                SESSION)));

        assertThat(session.getCompensations().createdCategoryNames()).containsExactly("Rozrywka");
        assertThat(dispatcher.instructions()).singleElement().isInstanceOf(ImportRows.class);
    }

    @Test
    void shouldRecordImportedCashChangesAndTheRollbackWindow() {
        IngestionSessionEntity session = running(IngestionStep.IMPORT, 1, 1);

        handler.handle(new RecordStepReplyCommand(succeeded(IngestionStep.IMPORT,
                stepId(session, IngestionStep.IMPORT, 1, 1),
                instructionId(session, IngestionStep.IMPORT, 1),
                new RowsImported(List.of(new ImportedPair("r1", BankTransactionId.of("TXN1"), CashChangeId.of("CC1000000001"))),
                        List.of()),
                SESSION)));

        assertThat(session.getCompensations().importedCashChangeIds()).containsExactly("CC1000000001");
        assertThat(session.getCompensations().rollbackDeadline()).isEqualTo(NOW.plusSeconds(3600));
        assertThat(session.getCounters().imported()).isEqualTo(1);
    }

    @Test
    void shouldRecordTheBalanceCheckWithoutInventingAnAdjustment() {
        IngestionSessionEntity session = running(IngestionStep.CONFIRM_BALANCE, 1, 1);
        session.recordCounters(new RowCounters(402, 402, 381, 15, 6, 381, 0, 381, 0), NOW);

        handler.handle(new RecordStepReplyCommand(succeeded(IngestionStep.CONFIRM_BALANCE,
                stepId(session, IngestionStep.CONFIRM_BALANCE, 1, 1),
                instructionId(session, IngestionStep.CONFIRM_BALANCE, 1),
                new BalanceConfirmed(BalanceSource.FROM_STATEMENT, LocalDate.parse("2025-12-31"),
                        Money.of(new BigDecimal("76047.25"), "PLN"),
                        Money.of(new BigDecimal("76040.00"), "PLN"),
                        Money.of(new BigDecimal("7.25"), "PLN"), null),
                SESSION)));

        assertThat(session.getBalanceCheck().difference().getAmount())
                .isEqualTo(new BigDecimal("7.25"));
        assertThat(session.getBalanceCheck().adjustmentCashChangeId())
                .withFailMessage("an adjustment is a real transaction with no counterpart at the bank")
                .isNull();
        assertThat(session.getBalanceCheck().awaitsDecision()).isTrue();
        assertThat(session.getPhase()).isEqualTo(IngestionPhase.IMPORTED);
    }

    @Test
    void shouldSettleGroupsAsTheResolutionComesBack() {
        IngestionSessionEntity session = running(IngestionStep.RESOLVE, 1, 1);
        session.recordGroups(groupRecords(), NOW);

        handler.handle(new RecordStepReplyCommand(succeeded(IngestionStep.RESOLVE,
                stepId(session, IngestionStep.RESOLVE, 1, 1),
                instructionId(session, IngestionStep.RESOLVE, 1),
                new CategoriesResolved(Map.of(new GroupKey("CLASS|BANK_FEE"), resolution()),
                        List.of(), null),
                SESSION)));

        assertThat(session.getGroups())
                .filteredOn(GroupRecord::isResolved)
                .singleElement()
                .satisfies(group -> {
                    assertThat(group.groupKey()).isEqualTo("CLASS|BANK_FEE");
                    assertThat(group.resolution().source()).isEqualTo(ResolutionSource.CLASSIFICATION);
                });
        assertThat(session.getCounters().resolved()).isEqualTo(1);
    }

    @Test
    void shouldRecordLearnedPatternsForUnlearning() {
        IngestionSessionEntity session = running(IngestionStep.LEARN, 1, 1);

        handler.handle(new RecordStepReplyCommand(succeeded(IngestionStep.LEARN,
                stepId(session, IngestionStep.LEARN, 1, 1),
                instructionId(session, IngestionStep.LEARN, 1),
                new DecisionsLearned(List.of("m1"), List.of("p1", "p2")), SESSION)));

        assertThat(session.getCompensations().learnedPatternIds()).containsExactly("p1", "p2");
        assertThat(session.getCompensations().createdMappingIds()).containsExactly("m1");
    }

    // ————————————————————————————————————————————————————— failure

    @Test
    void shouldRecordTheFailureAndKeepItAfterCompensating() {
        IngestionSessionEntity session = running(IngestionStep.PROVISION_CATEGORIES, 1,
                StepFailurePolicy.DEFAULT_MAX_ATTEMPTS);
        session.recordCompensations(Compensations.nothingYet()
                .withCreatedCategories(List.of("Rozrywka")), NOW);
        Failure cause = Failure.permanent(ErrorCode.INGESTION_STEP_FAILED,
                "category 'Rozrywka' could not be created", IngestionStep.PROVISION_CATEGORIES);

        handler.handle(new RecordStepReplyCommand(StepReply.failed(SESSION,
                stepId(session, IngestionStep.PROVISION_CATEGORIES, 1, StepFailurePolicy.DEFAULT_MAX_ATTEMPTS),
                IngestionStep.PROVISION_CATEGORIES,
                instructionId(session, IngestionStep.PROVISION_CATEGORIES, 1), cause, NOW)));

        assertThat(session.getFailure()).isEqualTo(cause);
        assertThat(session.getPhase()).isEqualTo(IngestionPhase.FAILED);
        assertThat(dispatcher.instructions())
                .withFailMessage("the chain is sent one at a time, so only the first goes now")
                .hasSize(1);
        assertThat(dispatcher.instructions().getFirst().step()).isEqualTo(IngestionStep.UNIMPORT);
    }

    @Test
    void shouldFailWithoutRetryingWhenTheCashFlowRefuses() {
        IngestionSessionEntity session = running(IngestionStep.IMPORT, 1, 1);
        Failure refusal = Failure.permanent(ErrorCode.CASHFLOW_CLOSED, "closed", IngestionStep.IMPORT);

        handler.handle(new RecordStepReplyCommand(StepReply.rejected(SESSION,
                stepId(session, IngestionStep.IMPORT, 1, 1), IngestionStep.IMPORT,
                instructionId(session, IngestionStep.IMPORT, 1), refusal, NOW)));

        assertThat(session.getPhase()).isEqualTo(IngestionPhase.FAILED);
        assertThat(session.getFailure().retryable()).isFalse();
        assertThat(dispatcher.instructions()).isEmpty();
    }

    /**
     * The definition of done's second half: three attempts are three records, not one overwritten - so
     * the session can say it retried and how long each try took.
     */
    @Test
    void shouldKeepStepHistoryAcrossRetries() {
        IngestionSessionEntity session = running(IngestionStep.IMPORT, 1, 1);
        Failure timeout = Failure.retryable(ErrorCode.INGESTION_STEP_FAILED, "timeout",
                IngestionStep.IMPORT);

        for (int attempt = 1; attempt < StepFailurePolicy.DEFAULT_MAX_ATTEMPTS; attempt++) {
            handler.handle(new RecordStepReplyCommand(StepReply.failed(SESSION,
                    stepId(session, IngestionStep.IMPORT, 1, attempt), IngestionStep.IMPORT,
                    instructionId(session, IngestionStep.IMPORT, 1), timeout, NOW)));
        }

        assertThat(session.getSteps())
                .hasSize(StepFailurePolicy.DEFAULT_MAX_ATTEMPTS)
                .extracting(step -> step.attempt())
                .containsExactly(1, 2, 3);
        assertThat(session.getSteps()).allSatisfy(step ->
                assertThat(step.instructionId())
                        .withFailMessage("a retry reuses the instruction id - that is what makes it one")
                        .isEqualTo(instructionId(session, IngestionStep.IMPORT, 1)));
        assertThat(dispatcher.instructions()).hasSize(StepFailurePolicy.DEFAULT_MAX_ATTEMPTS - 1);
    }

    // ————————————————————————————————————————————————————— asking

    @Test
    void shouldRecordQuestionsAndTheReasonForEveryGroupNotAsked() {
        IngestionSessionEntity session = afterClassify();

        handler.handle(new RecordStepReplyCommand(succeeded(IngestionStep.RESOLVE,
                stepId(session, IngestionStep.RESOLVE, 2, 1),
                instructionId(session, IngestionStep.RESOLVE, 2),
                new CategoriesResolved(Map.of(), openSummaries(), null), SESSION)));

        assertThat(session.getPhase()).isEqualTo(IngestionPhase.AWAITING_DECISION);
        assertThat(session.getDecisions()).hasSize(5);
        assertThat(session.openDecisions()).hasSize(5);
        assertThat(session.getDecisions()).allSatisfy(decision -> {
            assertThat(decision.autoResolveAt())
                    .withFailMessage("an unanswered question applies its recommendation after the TTL")
                    .isEqualTo(NOW.plusSeconds(24 * 3600));
            assertThat(decision.recommended()).isNotNull();
        });
        assertThat(session.getGroups())
                .filteredOn(GroupRecord::isResolved)
                .withFailMessage("the three groups nobody was asked about are settled, provisionally")
                .hasSize(3)
                .allSatisfy(group -> assertThat(group.resolution().provisional()).isTrue());
        assertThat(dispatcher.instructions()).isEmpty();
    }

    // ————————————————————————————————————————————————————— fixtures

    private static StepOutcome validated() {
        return new RowsValidated(402, 381, 15, 6, List.of(
                summary("MERCHANT|A|Zakupy|OUTFLOW", 0.5),
                summary("MERCHANT|B|Zakupy|OUTFLOW", 0.3),
                summary("CLASS|BANK_FEE", 0.2)), List.of(), List.of());
    }

    private static GroupSummary summary(String key, double share) {
        return new GroupSummary(new GroupKey(key), Type.OUTFLOW, 3,
                Money.of(new BigDecimal("100.00"), "PLN"), List.of("a", "b", "c"), null, "Zakupy",
                null, false, share);
    }

    private static Resolution resolution() {
        return new Resolution(new CategoryName("Opłaty"), null, Type.OUTFLOW,
                ResolutionSource.CLASSIFICATION, 100, false, "the word settles it");
    }

    private static List<GroupRecord> groupRecords() {
        return List.of(
                new GroupRecord("MERCHANT|A|Zakupy|OUTFLOW", Type.OUTFLOW, 3,
                        Money.of(new BigDecimal("100.00"), "PLN"), List.of(), 0.5,
                        "A", "Zakupy", "MERCHANT", false, null, null, null),
                new GroupRecord("CLASS|BANK_FEE", Type.OUTFLOW, 3,
                        Money.of(new BigDecimal("40.00"), "PLN"), List.of(), 0.2,
                        null, "Uncategorized", "BANK_FEE", false, null, null, null));
    }

    private static final double[] SHARES = {0.36, 0.17, 0.12, 0.09, 0.08, 0.04, 0.02, 0.01};

    private static List<GroupSummary> openSummaries() {
        List<GroupSummary> summaries = new ArrayList<>();
        for (int i = 0; i < SHARES.length; i++) {
            summaries.add(summary("MERCHANT|M" + i + "|Zakupy|OUTFLOW", SHARES[i]));
        }
        return summaries;
    }

    private static StepReply succeeded(IngestionStep step, String stepId, String instructionId,
                                       StepOutcome outcome, String sessionId) {
        return StepReply.succeeded(sessionId, stepId, step, instructionId, outcome, NOW);
    }

    private static String instructionId(IngestionSessionEntity session, IngestionStep step, int occurrence) {
        return IngestionSaga.instructionId(session, step, occurrence);
    }

    private static String stepId(IngestionSessionEntity session, IngestionStep step, int occurrence,
                                 int attempt) {
        return IngestionSaga.stepId(session, step, occurrence, attempt);
    }

    private IngestionSessionEntity session() {
        IngestionSessionEntity session = IngestionSessionEntity.builder()
                .sessionId(SESSION).cashFlowId(CASH_FLOW.id()).ownerId("U10000001")
                .detectedLanguage("pl").phase(IngestionPhase.PARSED)
                .policy(AutonomyPolicy.recommended()).createdAt(NOW).lastModifiedAt(NOW)
                .counters(RowCounters.none())
                .build();
        repository.sessions.put(SESSION, session);
        repository.saves = 0;
        return session;
    }

    private IngestionSessionEntity running(IngestionStep step, int occurrence, int attempt) {
        IngestionSessionEntity session = session();
        session.beginStep(stepId(session, step, occurrence, attempt), step, attempt,
                instructionId(session, step, occurrence), NOW, NOW.plusSeconds(300));
        return session;
    }

    private IngestionSessionEntity afterClassify() {
        IngestionSessionEntity session = session();
        session.beginStep("classify", IngestionStep.CLASSIFY, 1, "c", NOW, NOW.plusSeconds(60));
        session.finishStep("classify", StepStatus.SUCCEEDED, "r", null, NOW);
        List<GroupRecord> groups = new ArrayList<>();
        for (int i = 0; i < SHARES.length; i++) {
            groups.add(new GroupRecord("MERCHANT|M" + i + "|Zakupy|OUTFLOW", Type.OUTFLOW, 3,
                    Money.of(new BigDecimal("100.00"), "PLN"), List.of(), SHARES[i],
                    "M" + i, "Zakupy", "MERCHANT", false, null, null, null));
        }
        session.recordGroups(groups, NOW);
        session.beginStep(stepId(session, IngestionStep.RESOLVE, 2, 1), IngestionStep.RESOLVE, 1,
                instructionId(session, IngestionStep.RESOLVE, 2), NOW, NOW.plusSeconds(300));
        return session;
    }

    /** The repository in a map; the session object is shared, so a test reads what the handler wrote. */
    private static final class InMemorySessions implements DomainIngestionSessionRepository {

        private final Map<String, IngestionSessionEntity> sessions = new java.util.LinkedHashMap<>();
        private int saves;

        @Override
        public IngestionSessionEntity save(IngestionSessionEntity session) {
            saves++;
            sessions.put(session.getSessionId(), session);
            return session;
        }

        @Override
        public Optional<IngestionSessionEntity> findById(SessionId sessionId) {
            return Optional.ofNullable(sessions.get(sessionId.value()));
        }

        @Override
        public List<IngestionSessionEntity> findByCashFlow(CashFlowId cashFlowId) {
            return List.copyOf(sessions.values());
        }

        @Override
        public Optional<SessionId> activeSessionIdFor(CashFlowId cashFlowId) {
            return sessions.values().stream().filter(session -> !session.isTerminal())
                    .findFirst().map(IngestionSessionEntity::id);
        }

        @Override
        public Optional<IngestionSessionEntity> findBySha256(CashFlowId cashFlowId,
                                                            Fingerprint canonicalCsvFingerprint) {
            return Optional.empty();
        }

        @Override
        public List<IngestionSessionEntity> findStalled(Instant deadlineBefore) {
            return List.of();
        }

        int saveCount() {
            return saves;
        }
    }

    /** Keeps the instructions instead of sending them. */
    private static final class Dispatched implements StepDispatcher {

        private final List<SagaInstruction> instructions = new ArrayList<>();

        @Override
        public void dispatch(SagaInstruction instruction) {
            instructions.add(instruction);
        }

        @Override
        public String transport() {
            return "recording";
        }

        List<SagaInstruction> instructions() {
            return List.copyOf(instructions);
        }
    }
}
