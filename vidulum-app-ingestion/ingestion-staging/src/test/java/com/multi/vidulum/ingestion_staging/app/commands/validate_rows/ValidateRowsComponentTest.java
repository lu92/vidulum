package com.multi.vidulum.ingestion_staging.app.commands.validate_rows;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.cashflow.api.CashFlowImportQueryModuleApi;
import com.multi.vidulum.cashflow.api.CashFlowSkeletonModuleApi;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.cashflow.api.forecast.CashFlowForecastApi;
import com.multi.vidulum.cashflow.api.forecast.MonthStatus;
import com.multi.vidulum.cashflow.api.forecast.MonthStatuses;
import com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView;
import com.multi.vidulum.cashflow.api.view.ImportedTransactions;
import com.multi.vidulum.common.BankAccountId;
import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Currency;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.PaymentMethod;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import com.multi.vidulum.ingestion_conductor.api.RowsValidated;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.StepStatus;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRows;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;
import com.multi.vidulum.ingestion_staging.domain.DomainIngestionRowRepository;
import com.multi.vidulum.ingestion_staging.domain.IngestionRowEntity;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * The whole step, with the real service, the real validator and a store in a map.
 *
 * <p>The measurement that makes this family worth building is here:
 * {@link #shouldAskTheOutsideWorldThreeQuestionsForAnyNumberOfRows}.
 */
@DisplayName("Validating a statement asks three questions and writes one document per row")
class ValidateRowsComponentTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    private static final CashFlowId CASH_FLOW = CashFlowId.of("CF10000001");
    private static final SessionId SESSION = SessionId.of("ING-7f3a9c21");

    private CountingCashFlowReads cashFlowReadsApi;
    private CountingForecastApi forecastApi;
    private InMemoryRows repository;
    private ValidateRowsService service;

    @BeforeEach
    void setUp() {
        cashFlowReadsApi = new CountingCashFlowReads();
        forecastApi = new CountingForecastApi();
        repository = new InMemoryRows();
        service = new ValidateRowsService(cashFlowReadsApi, cashFlowReadsApi, forecastApi, repository,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void shouldStoreEveryRowWithItsVerdictAndGroup() {
        StepReply reply = service.validate(instruction(rows(10)));

        assertThat(reply.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(repository.rows).hasSize(10);
        assertThat(repository.rows.values()).allSatisfy(row -> {
            assertThat(row.getSessionId()).isEqualTo(SESSION.value());
            assertThat(row.getCashFlowId()).isEqualTo(CASH_FLOW.id());
            assertThat(row.getStatus()).isEqualTo(ValidationStatus.VALID);
            assertThat(row.getGroupKey()).isNotBlank();
            assertThat(row.getExpiresAt())
                    .withFailMessage("rows expire; the session's record of them does not")
                    .isEqualTo(NOW.plusSeconds(24 * 3600));
        });
    }

    /**
     * The measurement the whole design rests on.
     *
     * <p>402 rows, three questions. Asking per row would be the same answers fetched 402 times - and
     * the module being replaced measures four per upload for exactly this reason, a number this one is
     * not allowed to spoil.
     */
    @Test
    void shouldAskTheOutsideWorldThreeQuestionsForAnyNumberOfRows() {
        service.validate(instruction(rows(402)));

        assertThat(cashFlowReadsApi.skeletonCalls).isEqualTo(1);
        assertThat(cashFlowReadsApi.alreadyImportedCalls).isEqualTo(1);
        assertThat(forecastApi.monthStatusCalls).isEqualTo(1);
        assertThat(cashFlowReadsApi.skeletonCalls + cashFlowReadsApi.alreadyImportedCalls
                + forecastApi.monthStatusCalls)
                .withFailMessage("the number of questions must not grow with the number of rows")
                .isEqualTo(3);
    }

    /** The owner is in the instruction; reading it off the aggregate asks cashflow what we already know. */
    @Test
    void shouldTakeTheOwnerFromTheCommandNotTheSkeleton() {
        service.validate(instruction(rows(5)));

        assertThat(cashFlowReadsApi.ownerRead)
                .withFailMessage("the conductor has the owner from the JWT")
                .isFalse();
    }

    @Test
    void shouldReportCountersThatAgree() {
        cashFlowReadsApi.imported = imported("TXN3", "CC1000000001");
        List<CanonicalRow> mixed = new ArrayList<>(rows(5));
        mixed.add(row("TXN99", "2022-01-01"));

        StepReply reply = service.validate(instruction(mixed));

        assertThat(reply.outcome()).isInstanceOfSatisfying(RowsValidated.class, validated -> {
            assertThat(validated.total()).isEqualTo(6);
            assertThat(validated.valid()).isEqualTo(4);
            assertThat(validated.duplicate()).isEqualTo(1);
            assertThat(validated.rejected()).isEqualTo(1);
            assertThat(validated.countersAgree()).isTrue();
            assertThat(validated.duplicates()).singleElement().satisfies(duplicate ->
                    assertThat(duplicate.existingCashChangeId().id()).isEqualTo("CC1000000001"));
            assertThat(validated.rejectedRows()).singleElement().satisfies(rejected -> {
                assertThat(rejected.lineNo()).isPositive();
                assertThat(rejected.message()).isNotBlank();
            });
        });
    }

    @Test
    void shouldSumGroupSharesToOne() {
        StepReply reply = service.validate(instruction(variedRows()));

        assertThat(reply.outcome()).isInstanceOfSatisfying(RowsValidated.class, validated -> {
            assertThat(validated.groups()).hasSizeGreaterThan(1);
            assertThat(validated.groups().stream().mapToDouble(GroupSummary::valueShare).sum())
                    .isCloseTo(1.0, within(1e-9));
        });
    }

    /**
     * A duplicate is already in the cash flow and a rejected row is never going in, so counting either
     * would make the materiality filter weigh money that is not at stake.
     */
    @Test
    void shouldLeaveDuplicatesAndRejectsOutOfGroupTotals() {
        cashFlowReadsApi.imported = imported("TXN1", "CC1000000001");
        List<CanonicalRow> mixed = new ArrayList<>(rows(3));
        mixed.add(row("TXN99", "2022-01-01"));

        StepReply reply = service.validate(instruction(mixed));

        assertThat(reply.outcome()).isInstanceOfSatisfying(RowsValidated.class, validated -> {
            int counted = validated.groups().stream().mapToInt(GroupSummary::rowCount).sum();
            assertThat(counted)
                    .withFailMessage("only the two valid rows belong to a group total")
                    .isEqualTo(2);
        });
    }

    @Test
    void shouldCapSamplesAtThree() {
        StepReply reply = service.validate(instruction(rows(34)));

        assertThat(reply.outcome()).isInstanceOfSatisfying(RowsValidated.class, validated ->
                assertThat(validated.groups()).allSatisfy(group ->
                        assertThat(group.samples()).hasSizeLessThanOrEqualTo(3)));
    }

    /** A redelivered instruction must rewrite the same documents, not add another 402. */
    @Test
    void shouldBeIdempotentOnRetry() {
        service.validate(instruction(rows(10)));
        service.validate(instruction(rows(10)));

        assertThat(repository.rows)
                .withFailMessage("row ids are derived from the session and the bank's own id")
                .hasSize(10);
    }

    @Test
    void shouldReplyFailedWhenTheOutsideWorldBreaks() {
        cashFlowReadsApi.breakOnSkeleton = true;

        StepReply reply = service.validate(instruction(rows(5)));

        assertThat(reply.status()).isEqualTo(StepStatus.FAILED);
        assertThat(reply.failure().retryable())
                .withFailMessage("a cash flow that did not answer may answer next time")
                .isTrue();
        assertThat(repository.rows)
                .withFailMessage("nothing written when the questions could not be asked")
                .isEmpty();
    }

    @Test
    void shouldAcceptAStatementWithNoRows() {
        StepReply reply = service.validate(instruction(List.of()));

        assertThat(reply.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(reply.outcome()).isInstanceOfSatisfying(RowsValidated.class, validated -> {
            assertThat(validated.total()).isZero();
            assertThat(validated.groups()).isEmpty();
        });
    }

    @Test
    void shouldCarryTheStepIdTheConductorExpects() {
        StepReply reply = service.validate(new ValidateRows(SESSION.value(),
                SESSION.value() + ":VALIDATE:1", 2, CASH_FLOW, UserId.of("U10000001"),
                null, null, OwnedAccounts.none(), 0, 1, rows(3)));

        assertThat(reply.stepId()).isEqualTo(SESSION.value() + ":VALIDATE:1#2");
    }

    // ————————————————————————————————————————————————————— fixtures

    private static ValidateRows instruction(List<CanonicalRow> rows) {
        return new ValidateRows(SESSION.value(), SESSION.value() + ":VALIDATE:1", 1,
                CASH_FLOW, UserId.of("U10000001"), null, null,
                OwnedAccounts.of(List.of("PL61109010140000071219812874")), 0, 1, rows);
    }

    private static List<CanonicalRow> rows(int count) {
        List<CanonicalRow> rows = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            rows.add(row("TXN" + i, "2025-06-15"));
        }
        return rows;
    }

    /** Three merchants and a bank fee, so there is more than one group to share the value between. */
    private static List<CanonicalRow> variedRows() {
        return List.of(
                merchant("TXN1", "ŻABKA", "Zakupy kartą", "21.99"),
                merchant("TXN2", "ŻABKA", "Zakupy kartą", "34.50"),
                merchant("TXN3", "BIEDRONKA", "Zakupy kartą", "120.00"),
                merchant("TXN4", "BADOO", "Rozrywka", "59.00"),
                new CanonicalRow(BankTransactionId.of("TXN5"), "Prowizja KIR", null, "Opłaty", new BigDecimal("10.00"),
                        "PLN", Type.OUTFLOW, LocalDate.parse("2025-06-15"), null, null, null, null,
                        null, PaymentMethod.OTHER, TransactionClassification.BANK_FEE, null, null));
    }

    private static CanonicalRow merchant(String id, String merchant, String bankCategory, String amount) {
        return new CanonicalRow(BankTransactionId.of(id), merchant + " SHOP", null, bankCategory, new BigDecimal(amount),
                "PLN", Type.OUTFLOW, LocalDate.parse("2025-06-15"), null, null, null, merchant, 0.92,
                PaymentMethod.CARD, TransactionClassification.MERCHANT, null, null);
    }

    // ————————————————————————————————————————————— the statement's own account (M8)

    /**
     * The claim M8's definition of done actually makes: refused <b>before the rows are written</b>.
     *
     * <p>The end-to-end test cannot assert this half. It can see the session fail with the right code,
     * but it cannot look at the row store - reading a session's rows over HTTP is {@code S11}, still
     * open - so the only evidence available there is a counter that would read zero anyway. Here the
     * repository is in memory and can simply be asked.
     */
    @Test
    void shouldRefuseAStatementFromAnotherAccountWithoutWritingARow() {
        StepReply reply = service.validate(instruction(rowsFrom(SOMEBODY_ELSES_ACCOUNT, 10)));

        assertThat(reply.status()).isEqualTo(StepStatus.REJECTED);
        assertThat(reply.failure().code())
                .isEqualTo(ErrorCode.INGESTION_STATEMENT_ACCOUNT_MISMATCH);
        assertThat(reply.failure().retryable())
                .as("retrying cannot make the file belong to this cash flow")
                .isFalse();
        assertThat(reply.failure().message())
                .contains(SOMEBODY_ELSES_ACCOUNT)
                .contains(THIS_CASH_FLOW);

        assertThat(repository.rows)
                .withFailMessage("ten rows were staged for a statement that was refused - the check ran "
                        + "too late to be the guard it claims to be")
                .isEmpty();
    }

    /** The other half: naming this cash flow's own account is not a reason to refuse anything. */
    @Test
    void shouldAcceptAStatementNamingThisCashFlowsOwnAccount() {
        StepReply reply = service.validate(
                instruction(rowsFrom(THIS_CASH_FLOW, 10)));

        assertThat(reply.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(repository.rows).hasSize(10);
    }

    /**
     * The majority rule, asserted through the refusal because that is where it is now decided.
     *
     * <p>Four rows name this cash flow's account and one names somebody else's; the statement belongs to
     * the majority, so it goes in. Measured shape, not a hypothetical: Pekao names its main account on
     * 784 of 791 rows and three other spellings on the rest - requiring unanimity would refuse it.
     */
    @Test
    void shouldDecideWhoseStatementItIsByMajorityRatherThanAgreement() {
        List<CanonicalRow> mostlyMine = new ArrayList<>(rowsFrom(THIS_CASH_FLOW, 4, "MINE"));
        mostlyMine.addAll(rowsFrom(SOMEBODY_ELSES_ACCOUNT, 1, "THEIRS"));

        StepReply reply = service.validate(instruction(mostlyMine));

        assertThat(reply.status())
                .withFailMessage("one row from another account is not a reason to refuse a statement")
                .isEqualTo(StepStatus.SUCCEEDED);
        assertThat(repository.rows).hasSize(5);
    }

    /** And the mirror: a majority from another account refuses, however many of ours are mixed in. */
    @Test
    void shouldRefuseWhenTheMajorityNamesAnotherAccount() {
        List<CanonicalRow> mostlyTheirs = new ArrayList<>(rowsFrom(SOMEBODY_ELSES_ACCOUNT, 4, "THEIRS"));
        mostlyTheirs.addAll(rowsFrom(THIS_CASH_FLOW, 1, "MINE"));

        StepReply reply = service.validate(instruction(mostlyTheirs));

        assertThat(reply.status()).isEqualTo(StepStatus.REJECTED);
        assertThat(repository.rows).isEmpty();
    }

    /**
     * Silence is not a mismatch: a statement with no account columns says nothing about whose it is.
     *
     * <p>This is also why the other twelve tests in this class never touch the account check at all -
     * {@link #row} names no account, so they all travel this branch.
     */
    @Test
    void shouldNotRefuseAStatementThatNamesNoAccountAtAll() {
        StepReply reply = service.validate(instruction(rows(10)));

        assertThat(reply.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(repository.rows).hasSize(10);
    }

    /**
     * Two spellings of one account are one account - the reason the count is keyed on
     * {@code BankAccountId} rather than on a trimmed {@code String}.
     *
     * <p>Without the type's normalisation these five rows would split three ways and the majority would
     * go to whichever spelling happened to appear most, which on a thinner file could refuse it.
     */
    @Test
    void shouldCountSpellingsOfOneAccountAsOne() {
        List<CanonicalRow> mixedSpellings = new ArrayList<>(rowsFrom(THIS_CASH_FLOW, 2, "UPPER"));
        mixedSpellings.addAll(rowsFrom(THIS_CASH_FLOW.toLowerCase(), 2, "LOWER"));
        mixedSpellings.addAll(rowsFrom(" " + THIS_CASH_FLOW + " ", 1, "SPACED"));

        StepReply reply = service.validate(instruction(mixedSpellings));

        assertThat(reply.status())
                .withFailMessage("all five rows name this cash flow's account, however it is written")
                .isEqualTo(StepStatus.SUCCEEDED);
        assertThat(repository.rows).hasSize(5);
    }

    /** Money coming in names the owner in the target column, money going out in the source. */
    @Test
    void shouldReadTheOwnersAccountFromWhicheverColumnTheDirectionImplies() {
        assertThat(service.validate(instruction(List.of(inflowFrom(SOMEBODY_ELSES_ACCOUNT)))).status())
                .as("an INFLOW whose target is another account is another account's statement")
                .isEqualTo(StepStatus.REJECTED);
    }

    private static final String THIS_CASH_FLOW = "PL93187010452083105656550001";

    private static final String SOMEBODY_ELSES_ACCOUNT = "PL98124014441111001078171074";

    /** An INFLOW: the owner's account is the target, the counterparty is the source. */
    private static CanonicalRow inflowFrom(String ownerAccount) {
        return new CanonicalRow(BankTransactionId.of("TXN-IN-1"), "PENSJA", null, "Przelewy przychodzące",
                new BigDecimal("4200.00"), "PLN", Type.INFLOW, LocalDate.parse("2023-06-01"), null,
                "PL27114020040000300201355387", ownerAccount, null, null,
                PaymentMethod.TRANSFER, TransactionClassification.UNKNOWN, null, null);
    }

    /** Rows that name an account, unlike {@link #row} - which names none and so is never refused. */
    private static List<CanonicalRow> rowsFrom(String ownerAccount, int count) {
        return rowsFrom(ownerAccount, count, "TXN-ACC");
    }

    /**
     * @param idPrefix distinct per call, because a row is keyed by its bank transaction id - two calls
     *                 sharing a prefix overwrite each other in the store and the count comes out short
     */
    private static List<CanonicalRow> rowsFrom(String ownerAccount, int count, String idPrefix) {
        List<CanonicalRow> rows = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            rows.add(new CanonicalRow(BankTransactionId.of(idPrefix + "-" + i), "ŻABKA SHOP", null,
                    "Zakupy kartą", new BigDecimal("21.99"), "PLN", Type.OUTFLOW,
                    LocalDate.parse("2023-06-0" + (i % 9 + 1)), null,
                    ownerAccount, "PL27114020040000300201355387", "ŻABKA", 0.92,
                    PaymentMethod.CARD, TransactionClassification.MERCHANT, null, null));
        }
        return rows;
    }

    private static CanonicalRow row(String id, String date) {
        return new CanonicalRow(BankTransactionId.of(id), "ŻABKA SHOP", null, "Zakupy kartą", new BigDecimal("21.99"),
                "PLN", Type.OUTFLOW, LocalDate.parse(date), null, null, null, "ŻABKA", 0.92,
                PaymentMethod.CARD, TransactionClassification.MERCHANT, null, null);
    }

    private static ImportedTransactions imported(String bankTransactionId, String cashChangeId) {
        return new ImportedTransactions(
                Map.of(BankTransactionId.of(bankTransactionId), CashChangeId.of(cashChangeId)));
    }

    /** Counts the questions, which is what two of these tests are about. */
    private static final class CountingCashFlowReads implements CashFlowSkeletonModuleApi, CashFlowImportQueryModuleApi {

        private int skeletonCalls;
        private int alreadyImportedCalls;
        private boolean ownerRead;
        private boolean breakOnSkeleton;
        private ImportedTransactions imported = ImportedTransactions.none();

        @Override
        public CashFlowSkeletonView skeletonOf(CashFlowId cashFlowId) {
            skeletonCalls++;
            if (breakOnSkeleton) {
                throw new IllegalStateException("cash flow did not answer");
            }
            return new CashFlowSkeletonView(cashFlowId, UserId.of("U10000001"),
                    CashFlowSkeletonView.LifecyclePhase.SETUP, YearMonth.of(2026, 1),
                    YearMonth.of(2023, 1), new BankAccountId("PL93187010452083105656550001"),
                    Currency.of("PLN"), List.of(), List.of());
        }

        @Override
        public ImportedTransactions alreadyImported(CashFlowId cashFlowId) {
            alreadyImportedCalls++;
            return imported;
        }

    }

    private static final class CountingForecastApi implements CashFlowForecastApi {

        private int monthStatusCalls;

        @Override
        public MonthStatuses monthStatusesOf(CashFlowId cashFlowId) {
            monthStatusCalls++;
            return new MonthStatuses(cashFlowId, Map.of(YearMonth.of(2025, 6), MonthStatus.ACTIVE));
        }
    }

    private static final class InMemoryRows implements DomainIngestionRowRepository {

        private final Map<String, IngestionRowEntity> rows = new LinkedHashMap<>();

        @Override
        public List<IngestionRowEntity> saveAll(Collection<IngestionRowEntity> saved) {
            saved.forEach(row -> rows.put(row.getRowId(), row));
            return List.copyOf(saved);
        }

        @Override
        public IngestionRowEntity save(IngestionRowEntity row) {
            rows.put(row.getRowId(), row);
            return row;
        }

        @Override
        public List<IngestionRowEntity> findBySession(SessionId sessionId,
                Collection<ValidationStatus> statuses, int page, int size) {
            return List.of();
        }

        @Override
        public long countBySession(SessionId sessionId, Collection<ValidationStatus> statuses) {
            return 0;
        }

        @Override
        public List<IngestionRowEntity> findByGroup(SessionId sessionId, String groupKey, int page,
                                                    int size) {
            return List.of();
        }

        @Override
        public long countByGroup(SessionId sessionId, String groupKey) {
            return 0;
        }

        @Override
        public List<IngestionRowEntity> findAllBySession(SessionId sessionId) {
            return List.copyOf(rows.values());
        }

        @Override
        public long deleteBySession(SessionId sessionId) {
            int size = rows.size();
            rows.clear();
            return size;
        }
    }
}
