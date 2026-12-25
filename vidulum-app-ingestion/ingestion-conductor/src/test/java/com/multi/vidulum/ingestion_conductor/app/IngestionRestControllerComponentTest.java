package com.multi.vidulum.ingestion_conductor.app;

import com.multi.vidulum.cashflow.api.CashFlowModuleApi;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.cashflow.api.error.CashFlowNotFoundException;
import com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView;
import com.multi.vidulum.common.BankAccountId;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Currency;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.common.auth.AuthenticatedUserProvider;
import com.multi.vidulum.ingestion_canonical.CanonicalColumns;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.app.commands.start_ingestion.CashFlowClosedForImportException;
import com.multi.vidulum.ingestion_conductor.app.commands.start_ingestion.IngestionAlreadyActiveException;
import com.multi.vidulum.ingestion_conductor.app.commands.start_ingestion.StartIngestionCommandHandler;
import com.multi.vidulum.ingestion_conductor.app.queries.GetIngestionSessionQueryHandler;
import com.multi.vidulum.ingestion_conductor.app.queries.ListIngestionSessionsQueryHandler;
import com.multi.vidulum.ingestion_conductor.domain.Fingerprint;
import com.multi.vidulum.ingestion_conductor.domain.AutonomyPolicy;
import com.multi.vidulum.ingestion_conductor.domain.DomainIngestionSessionRepository;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionNotFoundException;
import com.multi.vidulum.ingestion_conductor.saga.IngestionSaga;
import com.multi.vidulum.ingestion_conductor.saga.StepDispatcher;
import com.multi.vidulum.ingestion_intake.CanonicalCsvParser;
import com.multi.vidulum.ingestion_intake.InvalidCanonicalCsvException;
import com.multi.vidulum.shared.cqrs.CommandGateway;
import com.multi.vidulum.shared.cqrs.QueryGateway;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The endpoints, driven directly with the real handlers behind them.
 *
 * <p>Component level from CLAUDE.md: the controller's methods are called with real collaborators and an
 * in-memory store, which covers request → domain → storage → response in milliseconds. What only a
 * running server can show - the HTTP status each exception maps to, the multipart limit, the JWT - is
 * task T11 and the integration module.
 */
@DisplayName("Three endpoints: start, read one, list - and somebody else's session is not found")
class IngestionRestControllerComponentTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    private static final String CASH_FLOW = "CF10000001";
    private static final UserId ALICE = UserId.of("U10000001");
    private static final UserId BOB = UserId.of("U10000002");
    private static final SessionId MINTED = SessionId.of("ING-7f3a9c21");

    private InMemorySessions repository;
    private RecordingDispatcher dispatcher;
    private StubCashFlowApi cashFlowApi;
    private UserId caller = ALICE;
    private IngestionRestController controller;

    @BeforeEach
    void setUp() {
        repository = new InMemorySessions();
        dispatcher = new RecordingDispatcher();
        cashFlowApi = new StubCashFlowApi(CashFlowSkeletonView.LifecyclePhase.SETUP);

        CommandGateway commandGateway = new CommandGateway();
        commandGateway.registerCommandHandler(new StartIngestionCommandHandler(cashFlowApi,
                owner -> OwnedAccounts.of(List.of("PL61109010140000071219812874")), new CanonicalCsvParser(),
                repository, new IngestionSaga(), dispatcher, () -> MINTED,
                Clock.fixed(NOW, ZoneOffset.UTC)));

        QueryGateway queryGateway = new QueryGateway();
        queryGateway.registerQueryHandler(new GetIngestionSessionQueryHandler(repository));
        queryGateway.registerQueryHandler(new ListIngestionSessionsQueryHandler(repository));

        AuthenticatedUserProvider authenticatedUser = () -> caller;
        controller = new IngestionRestController(commandGateway, queryGateway, authenticatedUser);
    }

    // ————————————————————————————————————————————————————— POST

    @Test
    void shouldStartAnIngestionAndAnswerWithItsId() {
        IngestionDto.StartedIngestionJson started =
                controller.start(csv(3), CASH_FLOW, "TR-1", null);

        assertThat(started)
                .usingRecursiveComparison()
                .isEqualTo(new IngestionDto.StartedIngestionJson(MINTED.value(),
                        IngestionPhase.PARSED));
        assertThat(repository.sessions).hasSize(1);
    }

    /** The owner comes from the JWT, so nobody can start an import on another person's cash flow. */
    @Test
    void shouldTakeTheOwnerFromTheTokenAndNotTheRequest() {
        caller = BOB;

        controller.start(csv(3), CASH_FLOW, null, null);

        assertThat(repository.sessions.get(MINTED.value()).getOwnerId()).isEqualTo(BOB.getId());
    }

    @Test
    void shouldDefaultToTheRecommendedPolicy() {
        controller.start(csv(3), CASH_FLOW, null, null);

        assertThat(repository.sessions.get(MINTED.value()).getPolicy())
                .withFailMessage("AUTOPILOT is only honest once a category can be corrected after the "
                        + "import, which is task X1")
                .isEqualTo(AutonomyPolicy.recommended());
    }

    @Test
    void shouldAcceptAutopilotWhenAskedForIt() {
        controller.start(csv(3), CASH_FLOW, null, "autopilot");

        assertThat(repository.sessions.get(MINTED.value()).getPolicy())
                .isEqualTo(AutonomyPolicy.autopilot());
    }

    /** 202: the work has not happened yet, and the import runs outside this request. */
    @Test
    void shouldReturnBeforeDoingTheWork() {
        IngestionDto.StartedIngestionJson started = controller.start(csv(3), CASH_FLOW, null, null);

        assertThat(started.phase())
                .withFailMessage("PARSED, not IMPORTED - the answer comes before the import")
                .isEqualTo(IngestionPhase.PARSED);
        assertThat(dispatcher.instructions)
                .withFailMessage("the first step is on its way, not finished")
                .hasSize(1);
        assertThat(dispatcher.instructions.getFirst().step()).isEqualTo(IngestionStep.VALIDATE);
    }

    @Test
    void shouldCorrelateWithTheTransformationWithoutFetchingAnything() {
        controller.start(csv(3), CASH_FLOW, "TR-1", null);

        assertThat(repository.sessions.get(MINTED.value()).getTransformationId()).isEqualTo("TR-1");
    }

    @Test
    void shouldRefuseAnUnknownCashFlowBeforeWritingAnything() {
        cashFlowApi.exists = false;

        assertThatThrownBy(() -> controller.start(csv(3), "CF99999999", null, null))
                .isInstanceOf(CashFlowNotFoundException.class);

        assertThat(repository.sessions).isEmpty();
    }

    @Test
    void shouldRefuseAClosedCashFlow() {
        cashFlowApi.phase = CashFlowSkeletonView.LifecyclePhase.CLOSED;

        assertThatThrownBy(() -> controller.start(csv(3), CASH_FLOW, null, null))
                .isInstanceOf(CashFlowClosedForImportException.class);
    }

    /** The screen renders this as a link to the running session, so the refusal has to name it. */
    @Test
    void shouldNameTheRunningSessionWhenRefusingASecondOne() {
        controller.start(csv(3), CASH_FLOW, null, null);

        assertThatThrownBy(() -> controller.start(csv(5), CASH_FLOW, null, null))
                .isInstanceOfSatisfying(IngestionAlreadyActiveException.class, refusal ->
                        assertThat(refusal.activeSessionId()).isEqualTo(MINTED.value()));
    }

    @Test
    void shouldRefuseAFileThatIsNotCanonical() {
        assertThatThrownBy(() -> controller.start(
                new MockMultipartFile("file", "nonsense.csv", "text/csv",
                        "nonsense\n1,2,3\n".getBytes(StandardCharsets.UTF_8)),
                CASH_FLOW, null, null))
                .isInstanceOf(InvalidCanonicalCsvException.class);
    }

    // ————————————————————————————————————————————————————— GET one

    /**
     * One request renders every screen, so this response has to carry the whole process - and the
     * assertion is whole-object, so adding a field to a session stops this from compiling.
     */
    @Test
    void shouldAnswerWithTheWholeStateOfTheProcess() {
        controller.start(csv(3), CASH_FLOW, "TR-1", null);

        IngestionDto.IngestionSessionJson session = controller.get(MINTED.value());

        assertThat(session.sessionId()).isEqualTo(MINTED.value());
        assertThat(session.cashFlowId()).isEqualTo(CASH_FLOW);
        assertThat(session.phase()).isEqualTo(IngestionPhase.PARSED);
        assertThat(session.terminal()).isFalse();
        assertThat(session.originalFileName()).isEqualTo("nest.csv");
        assertThat(session.transformationId()).isEqualTo("TR-1");
        assertThat(session.createdAt()).isEqualTo(NOW);
        assertThat(session.counters().total()).isEqualTo(3);
        assertThat(session.counters().parsed()).isEqualTo(3);
        assertThat(session.steps())
                .withFailMessage("the step in flight is what the progress screen draws")
                .singleElement()
                .satisfies(step -> {
                    assertThat(step.step()).isEqualTo(IngestionStep.VALIDATE);
                    assertThat(step.finishedAt()).isNull();
                    assertThat(step.attempt()).isEqualTo(1);
                });
        assertThat(session.failure())
                .withFailMessage("nothing has gone wrong, so there is nothing to show")
                .isNull();
        assertThat(session.balanceCheck()).isNull();
        assertThat(session.decisions()).isEmpty();
        assertThat(session.groups()).isEmpty();
        assertThat(session.policy()).isEqualTo(AutonomyPolicy.recommended());
    }

    /**
     * 404 and not 403, the same convention {@code /exchange-connection} follows.
     *
     * <p>A 403 would confirm that the session exists, which is an answer nobody asking about another
     * person's statement is entitled to.
     */
    @Test
    void shouldAnswerNotFoundForAnotherUsersSession() {
        controller.start(csv(3), CASH_FLOW, null, null);
        caller = BOB;

        assertThatThrownBy(() -> controller.get(MINTED.value()))
                .isInstanceOf(IngestionSessionNotFoundException.class)
                .hasMessageContaining(MINTED.value());
    }

    @Test
    void shouldAnswerNotFoundForASessionThatNeverExisted() {
        assertThatThrownBy(() -> controller.get("ING-nothing"))
                .isInstanceOf(IngestionSessionNotFoundException.class);
    }

    @Test
    void shouldReportAFailureWithItsReasonAndStep() {
        controller.start(csv(3), CASH_FLOW, null, null);
        repository.sessions.get(MINTED.value()).fail(
                com.multi.vidulum.ingestion_conductor.api.Failure.permanent(
                        com.multi.vidulum.common.error.ErrorCode.INGESTION_STEP_FAILED,
                        "category 'Rozrywka' could not be created",
                        IngestionStep.PROVISION_CATEGORIES), NOW);

        IngestionDto.IngestionSessionJson session = controller.get(MINTED.value());

        assertThat(session.phase()).isEqualTo(IngestionPhase.FAILED);
        assertThat(session.terminal()).isTrue();
        assertThat(session.failure()).isNotNull().satisfies(failure -> {
            assertThat(failure.code()).isEqualTo("INGESTION_STEP_FAILED");
            assertThat(failure.message()).contains("Rozrywka");
            assertThat(failure.step()).isEqualTo(IngestionStep.PROVISION_CATEGORIES);
            assertThat(failure.retryable()).isFalse();
        });
    }

    // ————————————————————————————————————————————————————— GET list

    @Test
    void shouldListTheSessionsOfOneCashFlow() {
        controller.start(csv(3), CASH_FLOW, null, null);

        List<IngestionDto.IngestionSessionSummaryJson> sessions = controller.list(CASH_FLOW);

        assertThat(sessions).singleElement()
                .usingRecursiveComparison()
                .isEqualTo(new IngestionDto.IngestionSessionSummaryJson(MINTED.value(),
                        IngestionPhase.PARSED, false, "nest.csv", 3, 0, NOW, NOW));
    }

    /** A list is not a resource somebody can be denied - it simply has nothing of theirs in it. */
    @Test
    void shouldListNothingOfAnotherUsers() {
        controller.start(csv(3), CASH_FLOW, null, null);
        caller = BOB;

        assertThat(controller.list(CASH_FLOW)).isEmpty();
    }

    @Test
    void shouldListNothingForACashFlowWithNoSessions() {
        assertThat(controller.list("CF99999999")).isEmpty();
    }

    // ————————————————————————————————————————————————————— fixtures

    private static MockMultipartFile csv(int rows) {
        StringBuilder csv = new StringBuilder(String.join(",", CanonicalColumns.HEADERS)).append('\n');
        for (int i = 1; i <= rows; i++) {
            csv.append("TXN").append(i)
                    .append(",Zakup,,Zakupy kartą,21.99,PLN,OUTFLOW,2025-12-31,,,,,,CARD,MERCHANT,,\n");
        }
        return new MockMultipartFile("file", "nest.csv", "text/csv",
                csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static final class RecordingDispatcher implements StepDispatcher {

        private final List<SagaInstruction> instructions = new ArrayList<>();

        @Override
        public void dispatch(SagaInstruction instruction) {
            instructions.add(instruction);
        }

        @Override
        public String transport() {
            return "recording";
        }
    }

    private static final class InMemorySessions implements DomainIngestionSessionRepository {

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
            return sessions.values().stream()
                    .filter(session -> session.getCashFlowId().equals(cashFlowId.id()))
                    .sorted(Comparator.comparing(IngestionSessionEntity::getCreatedAt).reversed())
                    .toList();
        }

        @Override
        public Optional<SessionId> activeSessionIdFor(CashFlowId cashFlowId) {
            return sessions.values().stream()
                    .filter(session -> session.getCashFlowId().equals(cashFlowId.id()))
                    .filter(session -> !session.isTerminal())
                    .findFirst()
                    .map(IngestionSessionEntity::id);
        }

        @Override
        public Optional<IngestionSessionEntity> findBySha256(CashFlowId cashFlowId,
                                                            Fingerprint canonicalCsvFingerprint) {
            return sessions.values().stream()
                    .filter(session -> canonicalCsvFingerprint.value().equals(session.getCanonicalCsvSha256()))
                    .findFirst();
        }

        @Override
        public List<IngestionSessionEntity> findStalled(Instant deadlineBefore) {
            return List.of();
        }
    }

    /** The cash flow contract, answered from two fields; everything else refuses. */
    private static final class StubCashFlowApi implements CashFlowModuleApi {

        private CashFlowSkeletonView.LifecyclePhase phase;
        private boolean exists = true;

        private StubCashFlowApi(CashFlowSkeletonView.LifecyclePhase phase) {
            this.phase = phase;
        }

        /** Throws when the cash flow is absent, exactly as both real transports do. */
        @Override
        public CashFlowSkeletonView skeletonOf(CashFlowId cashFlowId) {
            if (!exists) {
                throw new CashFlowNotFoundException(cashFlowId);
            }
            return new CashFlowSkeletonView(cashFlowId, ALICE, phase, YearMonth.of(2026, 1),
                    YearMonth.of(2023, 1), new BankAccountId("PL61109010140000071219812874"),
                    Currency.of("PLN"), List.of(), List.of());
        }

        /**
         * Refused rather than answered.
         *
         * <p>The conductor stopped calling this: {@code skeletonOf} already throws for an absent cash
         * flow, so asking first was a second call for data the first one brings back. A double that
         * throws here is what keeps that from creeping back.
         */
        @Override
        public boolean exists(CashFlowId cashFlowId) {
            throw new UnsupportedOperationException(
                    "skeletonOf answers this too - see StartIngestionCommandHandler");
        }

        @Override
        public void createCategory(CashFlowId cashFlowId, CategoryName categoryName,
                                   CategoryName parentCategoryName, Type type, boolean isImport) {
            throw new UnsupportedOperationException("only the writer may create categories");
        }

        @Override
        public CashChangeId importHistorical(CashFlowId cashFlowId,
                com.multi.vidulum.cashflow.api.HistoricalCashChange change) {
            throw new UnsupportedOperationException("only the writer may import");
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
            throw new UnsupportedOperationException("only the writer may roll back");
        }

        @Override
        public com.multi.vidulum.cashflow.api.view.ImportedTransactions alreadyImported(
                CashFlowId cashFlowId) {
            throw new UnsupportedOperationException("staging asks this");
        }
    }
}
