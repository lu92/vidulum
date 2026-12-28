package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.CategoriesProvisioned;
import com.multi.vidulum.ingestion_conductor.api.CategoriesResolved;
import com.multi.vidulum.ingestion_conductor.api.ImportMarked;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.ResolutionApplied;
import com.multi.vidulum.ingestion_conductor.api.RowsImported;
import com.multi.vidulum.ingestion_conductor.api.RowsValidated;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.StepOutcome;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import com.multi.vidulum.ingestion_conductor.app.commands.record_step_reply.RecordStepReplyCommand;
import com.multi.vidulum.ingestion_conductor.app.commands.record_step_reply.RecordStepReplyCommandHandler;
import com.multi.vidulum.ingestion_conductor.domain.Fingerprint;
import com.multi.vidulum.ingestion_conductor.domain.AutonomyPolicy;
import com.multi.vidulum.ingestion_conductor.domain.DomainIngestionSessionRepository;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.ingestion_conductor.domain.RowCounters;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The loop actually closes: dispatch, reply, decide, dispatch again, all the way to an ending.
 *
 * <p>Each piece is tested on its own elsewhere - the saga by a transition table, the booking by a
 * component test, the transport by a context runner. <b>This is the one that proves they fit
 * together</b>, which no amount of per-piece testing can.
 *
 * <p>In process, with a dispatcher that answers rather than sends, so it runs in milliseconds without
 * Kafka or Docker. The same flow over a real broker is task T9, and that one exists to prove this test
 * is not lying.
 */
@DisplayName("The saga walks a whole import from the first instruction to IMPORTED")
class SagaLoopClosesTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    private static final String SESSION = "ING-7f3a9c21";

    private final Sessions repository = new Sessions();
    private final IngestionSaga saga = new IngestionSaga();
    private final AnsweringDispatcher dispatcher = new AnsweringDispatcher();
    private final RecordStepReplyCommandHandler bookings = new RecordStepReplyCommandHandler(
            repository, saga, dispatcher, Clock.fixed(NOW, ZoneOffset.UTC));

    /** AUTOPILOT, so nothing stops to ask and the whole path runs in one go. */
    @Test
    void shouldReachImportedWithoutAskingAnything() {
        IngestionSessionEntity session = session(AutonomyPolicy.autopilot());
        dispatcher.answerWith(bookings);

        start(session);

        assertThat(session.getPhase()).isEqualTo(IngestionPhase.IMPORTED);
        assertThat(session.getDecisions())
                .withFailMessage("AUTOPILOT asks nothing at all")
                .isEmpty();
        assertThat(dispatcher.steps())
                .withFailMessage("the free ladder settled everything, so the model was never asked")
                .containsExactly(
                        IngestionStep.VALIDATE,
                        IngestionStep.RESOLVE,
                        IngestionStep.APPLY_RESOLUTION,
                        IngestionStep.PROVISION_CATEGORIES,
                        IngestionStep.IMPORT,
                        IngestionStep.MARK_IMPORTED);
        assertThat(session.getCounters().imported()).isEqualTo(381);
        assertThat(session.getCounters().countersAgree()).isTrue();
        assertThat(session.getSteps())
                .withFailMessage("six steps, each closed exactly once")
                .hasSize(6)
                .allSatisfy(step -> assertThat(step.finishedAt()).isNotNull());
        assertThat(session.getCompensations().importedCashChangeIds()).hasSize(381);
    }

    /** One failed row makes it a result, not a failure - the owner can attest the rest. */
    @Test
    void shouldReachPartiallyImportedWhenSomeRowsDidNotGoIn() {
        IngestionSessionEntity session = session(AutonomyPolicy.autopilot());
        dispatcher.failRowsOnImport(15);
        dispatcher.answerWith(bookings);

        start(session);

        assertThat(session.getPhase()).isEqualTo(IngestionPhase.PARTIALLY_IMPORTED);
        assertThat(session.getCounters().failedToImport()).isEqualTo(15);
        assertThat(session.getFailure())
                .withFailMessage("a partial import is a result, not a failure")
                .isNull();
    }

    /** With questions in play the loop stops where it should, and only there. */
    @Test
    void shouldStopAtTheQuestionsAndGoNoFurther() {
        IngestionSessionEntity session = session(AutonomyPolicy.recommended());
        dispatcher.leaveGroupsOpen(8);
        dispatcher.answerWith(bookings);

        start(session);

        assertThat(session.getPhase()).isEqualTo(IngestionPhase.AWAITING_DECISION);
        assertThat(session.openDecisions()).hasSize(5);
        assertThat(dispatcher.steps())
                .withFailMessage("the model is asked once the free ladder gives up, and not before")
                .containsExactly(IngestionStep.VALIDATE, IngestionStep.RESOLVE,
                        IngestionStep.CLASSIFY, IngestionStep.RESOLVE);
    }

    private void start(IngestionSessionEntity session) {
        NextAction action = saga.start(session, List.of(), OwnedAccounts.none(), NOW);
        SagaInstruction first = ((NextAction.Dispatch) action).instruction();
        session.beginStep(IngestionSaga.stepId(session, first.step(), 1, 1), first.step(), 1,
                first.instructionId(), NOW, saga.deadlineFor(NOW));
        repository.save(session);
        dispatcher.dispatch(first);
    }

    private IngestionSessionEntity session(AutonomyPolicy policy) {
        IngestionSessionEntity session = IngestionSessionEntity.builder()
                .sessionId(SESSION).cashFlowId("CF10000001").ownerId("U10000001")
                .detectedLanguage("pl").phase(IngestionPhase.PARSED).policy(policy)
                .createdAt(NOW).lastModifiedAt(NOW).counters(RowCounters.none())
                .build();
        repository.sessions.put(SESSION, session);
        return session;
    }

    /**
     * A dispatcher that answers instead of sending.
     *
     * <p>Each instruction is recorded and then replied to with the outcome that step would produce - which
     * is what turns six separate decisions into one walk through the whole flow. The reply is fed back
     * through the real booking handler, so nothing in the loop is simulated except the workers.
     */
    private static final class AnsweringDispatcher implements StepDispatcher {

        private final List<IngestionStep> steps = new ArrayList<>();
        private RecordStepReplyCommandHandler bookings;
        private int failedRows;
        private int openGroups;

        void answerWith(RecordStepReplyCommandHandler bookings) {
            this.bookings = bookings;
        }

        void failRowsOnImport(int rows) {
            this.failedRows = rows;
        }

        void leaveGroupsOpen(int groups) {
            this.openGroups = groups;
        }

        @Override
        public void dispatch(SagaInstruction instruction) {
            steps.add(instruction.step());
            if (bookings == null) {
                return;
            }
            bookings.handle(new RecordStepReplyCommand(StepReply.succeeded(instruction.sessionId(),
                    IngestionSaga.stepId(sessionOf(instruction), instruction.step(),
                            occurrenceIn(instruction.instructionId()), instruction.attempt()),
                    instruction.step(), instruction.instructionId(), outcomeFor(instruction.step()), NOW)));
        }

        @Override
        public String transport() {
            return "answering";
        }

        List<IngestionStep> steps() {
            return List.copyOf(steps);
        }

        private StepOutcome outcomeFor(IngestionStep step) {
            return switch (step) {
                case VALIDATE -> new RowsValidated(402, 381, 15, 6, groups(), List.of(), List.of());
                // Open groups stay open across both passes here, which is what drives the saga from
                // the first pass to CLASSIFY and from the second to the questions. A worker that
                // settled them on the second pass would be a different scenario - the autopilot test
                // above, where the list is empty from the start.
                case RESOLVE -> new CategoriesResolved(resolved(), open(), null);
                case CLASSIFY -> new com.multi.vidulum.ingestion_conductor.api.GroupsClassified(
                        List.of(), openGroups);
                case APPLY_RESOLUTION -> new ResolutionApplied(381, 0);
                case PROVISION_CATEGORIES -> CategoriesProvisioned.nothingToDo();
                case IMPORT -> new RowsImported(pairs(381 - failedRows), failed(failedRows));
                case MARK_IMPORTED -> new ImportMarked(381 - failedRows);
                default -> throw new IllegalStateException("no worker answers " + step + " here");
            };
        }

        private List<GroupSummary> groups() {
            List<GroupSummary> groups = new ArrayList<>(open());
            if (groups.isEmpty()) {
                groups.add(summary("CLASS|BANK_FEE", 1.0));
            }
            return groups;
        }

        private List<GroupSummary> open() {
            double[] shares = {0.36, 0.17, 0.12, 0.09, 0.08, 0.04, 0.02, 0.01};
            List<GroupSummary> groups = new ArrayList<>();
            for (int i = 0; i < openGroups; i++) {
                groups.add(summary("MERCHANT|M" + i + "|Zakupy|OUTFLOW", shares[i % shares.length]));
            }
            return groups;
        }

        private Map<GroupKey, Resolution> resolved() {
            Map<GroupKey, Resolution> settled = new LinkedHashMap<>();
            if (openGroups == 0) {
                settled.put(new GroupKey("CLASS|BANK_FEE"), new Resolution(
                        new CategoryName("Opłaty"), null, Type.OUTFLOW,
                        ResolutionSource.CLASSIFICATION, 100, false, "the word settles it"));
            }
            return settled;
        }

        private static GroupSummary summary(String key, double share) {
            return new GroupSummary(new GroupKey(key), Type.OUTFLOW, 3,
                    Money.of(new BigDecimal("100.00"), "PLN"), List.of("a"), null, "Zakupy", null,
                    false, share);
        }

        private static List<ImportedPair> pairs(int count) {
            List<ImportedPair> pairs = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                pairs.add(new ImportedPair("r" + i, BankTransactionId.of("TXN" + i),
                        CashChangeId.of(String.format("CC%010d", 1000000000L + i))));
            }
            return pairs;
        }

        private static List<com.multi.vidulum.ingestion_conductor.api.value.RejectedRow> failed(int count) {
            List<com.multi.vidulum.ingestion_conductor.api.value.RejectedRow> rows = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                rows.add(new com.multi.vidulum.ingestion_conductor.api.value.RejectedRow(
                        "r" + i, i, com.multi.vidulum.common.error.ErrorCode.INGESTION_STEP_FAILED,
                        "did not go in"));
            }
            return rows;
        }

        private static IngestionSessionEntity sessionOf(SagaInstruction instruction) {
            return IngestionSessionEntity.builder().sessionId(instruction.sessionId()).build();
        }

        private static int occurrenceIn(String instructionId) {
            int lastColon = instructionId.lastIndexOf(':');
            return lastColon < 0 ? 1 : Integer.parseInt(instructionId.substring(lastColon + 1));
        }
    }

    private static final class Sessions implements DomainIngestionSessionRepository {

        private final Map<String, IngestionSessionEntity> sessions = new LinkedHashMap<>();

        @Override
        public IngestionSessionEntity save(IngestionSessionEntity session) {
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
            return Optional.empty();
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
    }
}
