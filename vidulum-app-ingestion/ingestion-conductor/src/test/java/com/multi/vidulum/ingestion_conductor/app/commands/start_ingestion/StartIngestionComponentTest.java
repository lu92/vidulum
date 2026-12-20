package com.multi.vidulum.ingestion_conductor.app.commands.start_ingestion;

import com.multi.vidulum.cashflow.api.CashFlowModuleApi;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.cashflow.api.error.CashFlowNotFoundException;
import com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView;
import com.multi.vidulum.common.BankAccountId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Currency;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.ingestion_canonical.CanonicalColumns;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_conductor.api.command.ValidateRowsCommand;
import com.multi.vidulum.ingestion_conductor.domain.AutonomyPolicy;
import com.multi.vidulum.ingestion_conductor.domain.Fingerprint;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.ingestion_conductor.saga.IngestionSaga;
import com.multi.vidulum.ingestion_intake.CanonicalCsvParser;
import com.multi.vidulum.ingestion_intake.InvalidCanonicalCsvException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The start of an ingestion, with the real handler, the real saga and the real parser.
 *
 * <p>Component level: no Spring, real collaborators, an in-memory store. The cash flow contract is a
 * double because a <i>running</i> cash flow means the implementation, and a worker that could see the
 * implementation is the thing this family's Maven boundaries exist to prevent.
 */
@DisplayName("Starting an ingestion refuses early and never starts twice on one file")
class StartIngestionComponentTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    private static final CashFlowId CASH_FLOW = CashFlowId.of("CF10000001");
    private static final UserId OWNER = UserId.of("U10000001");
    private static final SessionId MINTED = SessionId.of("ING-7f3a9c21");
    private static final List<String> OWNED_ACCOUNTS = List.of("PL61109010140000071219812874");

    private InMemoryIngestionSessionRepository repository;
    private RecordingStepDispatcher dispatcher;
    private StubCashFlowApi cashFlowApi;
    private StartIngestionCommandHandler handler;

    @BeforeEach
    void setUp() {
        repository = new InMemoryIngestionSessionRepository();
        dispatcher = new RecordingStepDispatcher();
        cashFlowApi = new StubCashFlowApi(CashFlowSkeletonView.LifecyclePhase.SETUP);
        handler = new StartIngestionCommandHandler(cashFlowApi, owner -> OwnedAccounts.of(OWNED_ACCOUNTS),
                new CanonicalCsvParser(), repository, new IngestionSaga(), dispatcher, () -> MINTED,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void shouldStartSessionAndDispatchValidate() {
        SessionId sessionId = handler.handle(command(csv(3)));

        assertThat(sessionId).isEqualTo(MINTED);
        IngestionSessionEntity session = repository.findById(sessionId).orElseThrow();
        assertThat(session.getPhase()).isEqualTo(IngestionPhase.PARSED);
        assertThat(session.getCashFlowId()).isEqualTo(CASH_FLOW.id());
        assertThat(session.getOwnerId()).isEqualTo(OWNER.getId());
        assertThat(session.getCounters().total()).isEqualTo(3);
        assertThat(session.getCounters().parsed()).isEqualTo(3);
        assertThat(session.getPolicy()).isEqualTo(AutonomyPolicy.recommended());

        assertThat(dispatcher.dispatched()).singleElement()
                .isInstanceOfSatisfying(ValidateRowsCommand.class, validate -> {
                    assertThat(validate.rows()).hasSize(3);
                    assertThat(validate.cashFlowId()).isEqualTo(CASH_FLOW);
                    assertThat(validate.owner()).isEqualTo(OWNER);
                    assertThat(validate.attempt()).isEqualTo(1);
                });
    }

    /** The record goes in before the command goes out, so a crash leaves something resumable. */
    @Test
    void shouldRecordTheStepBeforeSendingIt() {
        handler.handle(command(csv(3)));

        IngestionSessionEntity session = repository.findById(MINTED).orElseThrow();
        assertThat(session.getSteps()).singleElement().satisfies(step -> {
            assertThat(step.step()).isEqualTo(IngestionStep.VALIDATE);
            assertThat(step.finishedAt()).isNull();
            assertThat(step.deadline()).isEqualTo(NOW.plus(IngestionSaga.DEFAULT_STEP_TIMEOUT));
        });
        assertThat(session.isCurrentCommand(dispatcher.dispatched().getFirst().commandId())).isTrue();
    }

    @Test
    void shouldAnswerNotFoundWhenCashFlowDoesNotExist() {
        cashFlowApi.exists = false;

        assertThatThrownBy(() -> handler.handle(command(csv(3))))
                .isInstanceOf(CashFlowNotFoundException.class);

        assertThat(repository.size())
                .withFailMessage("a 404 that leaves a half-born session behind is worse than a 404")
                .isZero();
        assertThat(dispatcher.dispatched()).isEmpty();
    }

    @Test
    void shouldRefuseWhenCashFlowIsClosed() {
        cashFlowApi = new StubCashFlowApi(CashFlowSkeletonView.LifecyclePhase.CLOSED);
        handler = new StartIngestionCommandHandler(cashFlowApi, owner -> OwnedAccounts.of(OWNED_ACCOUNTS),
                new CanonicalCsvParser(), repository, new IngestionSaga(), dispatcher, () -> MINTED,
                Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> handler.handle(command(csv(3))))
                .isInstanceOf(CashFlowClosedForImportException.class);

        assertThat(repository.size()).isZero();
    }

    /** A double-click, not a conflict - so this is checked before the active-session guard. */
    @Test
    void shouldReturnTheSameSessionForTheSameFile() {
        byte[] file = csv(3);

        SessionId first = handler.handle(command(file));
        SessionId second = handler.handle(command(file));

        assertThat(second).isEqualTo(first);
        assertThat(repository.size()).isEqualTo(1);
        assertThat(dispatcher.dispatched())
                .withFailMessage("the second upload must not start the pipeline again")
                .hasSize(1);
    }

    @Test
    void shouldRefuseSecondConcurrentSessionInSetup() {
        handler.handle(command(csv(3)));

        assertThatThrownBy(() -> handler.handle(command(csv(5))))
                .isInstanceOfSatisfying(IngestionAlreadyActiveException.class, refusal ->
                        assertThat(refusal.activeSessionId())
                                .withFailMessage("the screen links to the running session, so the "
                                        + "refusal has to name it")
                                .isEqualTo(MINTED.value()));

        assertThat(repository.size()).isEqualTo(1);
    }

    @Test
    void shouldAllowASecondSessionOnceTheFirstIsTerminal() {
        handler.handle(command(csv(3)));
        repository.findById(MINTED).orElseThrow().moveTo(IngestionPhase.COMPENSATED, NOW);

        SessionId second = handler.handle(command(csv(5)));

        assertThat(second).isEqualTo(MINTED);
        assertThat(dispatcher.dispatched()).hasSize(2);
    }

    /**
     * Once the cash flow is OPEN, each upload adds to a history nobody rolls back wholesale, so
     * overlapping sessions stop being dangerous - the ongoing mode task S17 builds on.
     */
    @Test
    void shouldNotGuardConcurrencyOnceTheCashFlowIsOpen() {
        cashFlowApi = new StubCashFlowApi(CashFlowSkeletonView.LifecyclePhase.OPEN);
        handler = new StartIngestionCommandHandler(cashFlowApi, owner -> OwnedAccounts.of(OWNED_ACCOUNTS),
                new CanonicalCsvParser(), repository, new IngestionSaga(), dispatcher, () -> MINTED,
                Clock.fixed(NOW, ZoneOffset.UTC));
        handler.handle(command(csv(3)));

        assertThat(handler.handle(command(csv(5)))).isEqualTo(MINTED);
    }

    @Test
    void shouldRefuseAFileThatIsNotCanonical() {
        assertThatThrownBy(() -> handler.handle(command("nonsense\n1,2,3\n".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(InvalidCanonicalCsvException.class);

        assertThat(repository.size()).isZero();
    }

    /** A broken row is a counter, not a refusal - one bad line must not cost the other 401. */
    @Test
    void shouldCountBadRowsWithoutRefusingTheFile() {
        String withOneBadDate = header() + row(1) + row(2).replace("2025-12-31", "2023-13-45") + row(3);

        SessionId sessionId = handler.handle(command(withOneBadDate.getBytes(StandardCharsets.UTF_8)));

        IngestionSessionEntity session = repository.findById(sessionId).orElseThrow();
        assertThat(session.getCounters().total()).isEqualTo(3);
        assertThat(session.getCounters().parsed()).isEqualTo(2);
        assertThat(session.getCounters().rejected()).isEqualTo(1);
        assertThat(session.getPhase()).isEqualTo(IngestionPhase.PARSED);
    }

    @Test
    void shouldAcceptAnEmptyStatement() {
        SessionId sessionId = handler.handle(command(header().getBytes(StandardCharsets.UTF_8)));

        IngestionSessionEntity session = repository.findById(sessionId).orElseThrow();
        assertThat(session.getCounters().total()).isZero();
        assertThat(dispatcher.dispatched()).singleElement()
                .isInstanceOfSatisfying(ValidateRowsCommand.class, validate ->
                        assertThat(validate.rows()).isEmpty());
    }

    @Test
    void shouldKeepTheGivenPolicyRatherThanTheDefault() {
        SessionId sessionId = handler.handle(new StartIngestionCommand(CASH_FLOW, OWNER, csv(3),
                "nest.csv", "TR-1", AutonomyPolicy.autopilot()));

        assertThat(repository.findById(sessionId).orElseThrow().getPolicy())
                .withFailMessage("the policy is copied onto the session so an audit is repeatable")
                .isEqualTo(AutonomyPolicy.autopilot());
    }

    @Test
    void shouldCorrelateWithTheTransformationWithoutCallingTheAdapter() {
        SessionId sessionId = handler.handle(command(csv(3)));

        IngestionSessionEntity session = repository.findById(sessionId).orElseThrow();
        assertThat(session.getTransformationId()).isEqualTo("TR-1");
        assertThat(session.getOriginalFileName()).isEqualTo("nest.csv");
    }

    /**
     * The owner's own accounts travel in the command, because the contract that knows them is
     * caller-scoped and this request is the only place in an ingestion holding a JWT.
     */
    @Test
    void shouldCarryTheOwnersAccountsIntoTheCommand() {
        handler.handle(command(csv(3)));

        assertThat(dispatcher.dispatched()).singleElement()
                .isInstanceOfSatisfying(ValidateRowsCommand.class, validate ->
                        assertThat(validate.ownedAccounts())
                                .withFailMessage("a Kafka listener holds no security context, so it "
                                        + "could not ask for these itself")
                                .isEqualTo(OwnedAccounts.of(OWNED_ACCOUNTS)));
    }

    /** Two files differing by one byte are two sessions, which is what makes the fingerprint worth taking. */
    @Test
    void shouldTreatADifferentFileAsADifferentSession() {
        assertThat(Fingerprint.of(csv(3)))
                .isNotEqualTo(Fingerprint.of(csv(4)));
        assertThat(Fingerprint.of(csv(3)).value())
                .withFailMessage("a SHA-256 digest is 64 hex characters")
                .hasSize(64);
    }

    // ————————————————————————————————————————————————————— fixtures

    private static StartIngestionCommand command(byte[] csv) {
        return new StartIngestionCommand(CASH_FLOW, OWNER, csv, "nest.csv", "TR-1", null);
    }

    private static byte[] csv(int rows) {
        StringBuilder csv = new StringBuilder(header());
        for (int i = 1; i <= rows; i++) {
            csv.append(row(i));
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String header() {
        return String.join(",", CanonicalColumns.HEADERS) + "\n";
    }

    private static String row(int i) {
        return "TXN" + i + ",Zakup " + i + ",,Zakupy kartą,21.99,PLN,OUTFLOW,2025-12-31,,,,,,CARD,MERCHANT,,\n";
    }

    /** The cash flow contract, answered from a field - no implementation in this module's classpath. */
    private static final class StubCashFlowApi implements CashFlowModuleApi {

        private final CashFlowSkeletonView.LifecyclePhase phase;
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
            return new CashFlowSkeletonView(cashFlowId, OWNER, phase, YearMonth.of(2026, 1),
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

        /**
         * Everything below is refused rather than stubbed, on purpose.
         *
         * <p>The conductor calls exactly two methods of this contract - {@code exists} and
         * {@code skeletonOf} - and task T2 will check that at the level of method calls. Until then, a
         * double that throws on the other seven is the cheapest way to notice if that ever stops being
         * true: writing to the cash flow is the writer's job alone.
         */
        @Override
        public void createCategory(CashFlowId cashFlowId, CategoryName categoryName,
                                   CategoryName parentCategoryName, Type type, boolean isImport) {
            throw new UnsupportedOperationException("only the writer may create categories");
        }

        @Override
        public com.multi.vidulum.common.CashChangeId importHistorical(CashFlowId cashFlowId,
                com.multi.vidulum.cashflow.api.HistoricalCashChange change) {
            throw new UnsupportedOperationException("only the writer may import");
        }

        @Override
        public List<com.multi.vidulum.common.CashChangeId> appendExpected(CashFlowId cashFlowId,
                String sourceRuleId, List<com.multi.vidulum.cashflow.api.ExpectedCashChange> changes) {
            throw new UnsupportedOperationException("not ingestion's business");
        }

        @Override
        public com.multi.vidulum.cashflow.api.DeletedExpectedCashChanges deleteExpected(
                CashFlowId cashFlowId, String sourceRuleId,
                List<com.multi.vidulum.common.CashChangeId> cashChangeIds) {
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
        public com.multi.vidulum.cashflow.api.view.ImportedTransactions alreadyImported(CashFlowId cashFlowId) {
            throw new UnsupportedOperationException("staging asks this, not the conductor");
        }
    }
}
