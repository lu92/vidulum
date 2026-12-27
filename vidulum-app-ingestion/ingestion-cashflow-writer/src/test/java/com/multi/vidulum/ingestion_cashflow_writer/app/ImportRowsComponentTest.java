package com.multi.vidulum.ingestion_cashflow_writer.app;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.cashflow.api.CashFlowModuleApi;
import com.multi.vidulum.cashflow.api.HistoricalCashChange;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.cashflow.api.error.CashFlowNotFoundException;
import com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_canonical.PaymentMethod;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import com.multi.vidulum.ingestion_conductor.api.ImportProgress;
import com.multi.vidulum.ingestion_conductor.api.RowsImported;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.StepReplyPublisher;
import com.multi.vidulum.ingestion_conductor.api.StepStatus;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRows;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import com.multi.vidulum.ingestion_staging.api.IngestionRowsApi;
import com.multi.vidulum.ingestion_staging.api.RowCounts;
import com.multi.vidulum.ingestion_staging.api.RowFilter;
import com.multi.vidulum.ingestion_staging.api.RowPage;
import com.multi.vidulum.ingestion_staging.api.StagedRowView;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The import itself: what reaches the cash flow, what the owner sees while it happens, and what a
 * single bad row costs.
 */
@DisplayName("Rows reach the cash flow with their scale and zone intact, and one failure costs one row")
class ImportRowsComponentTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    private static final CashFlowId CASH_FLOW = CashFlowId.of("CF10000001");
    private static final SessionId SESSION = SessionId.of("ING-7f3a9c21");

    private RecordingCashFlowApi cashFlowApi;
    private StubRows rows;
    private RecordingReplies replies;
    private ImportRowsService service;

    @BeforeEach
    void setUp() {
        cashFlowApi = new RecordingCashFlowApi();
        rows = new StubRows();
        replies = new RecordingReplies();
        service = new ImportRowsService(cashFlowApi, rows, replies, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void shouldImportEveryValidRow() {
        rows.give(381);

        StepReply reply = service.importRows(instruction(100, 50));

        assertThat(cashFlowApi.imported).hasSize(381);
        assertThat(reply.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(reply.outcome()).isInstanceOfSatisfying(RowsImported.class, imported -> {
            assertThat(imported.pairs()).hasSize(381);
            assertThat(imported.failed()).isEmpty();
            assertThat(imported.pairs()).extracting(ImportedPair::rowId).doesNotHaveDuplicates();
        });
    }

    /** The filter does the narrowing; nothing here asks for a duplicate or a rejected row. */
    @Test
    void shouldReadOnlyValidRows() {
        rows.give(381);

        service.importRows(instruction(100, 50));

        assertThat(rows.filtersAsked)
                .withFailMessage("asking for everything and filtering here would import duplicates")
                .allSatisfy(filter -> assertThat(filter.statuses())
                        .containsExactly(ValidationStatus.VALID));
    }

    /** Equal under compareTo is not equal under equals, and equals is what storage uses. */
    @Test
    void shouldPreserveMoneyScale() {
        rows.giveOne(row("r1", "TXN1", new BigDecimal("1234.50"), "2023-01-13"));

        service.importRows(instruction(100, 50));

        assertThat(cashFlowApi.imported).singleElement().satisfies(change -> {
            assertThat(change.money().getAmount()).isEqualTo(new BigDecimal("1234.50"));
            assertThat(change.money().getCurrency()).isEqualTo("PLN");
        });
    }

    /** A statement knows no due date; inventing one would be inventing data. */
    @Test
    void shouldSetDueDateToPaidDate() {
        rows.giveOne(row("r1", "TXN1", new BigDecimal("21.99"), "2023-01-13"));

        service.importRows(instruction(100, 50));

        assertThat(cashFlowApi.imported).singleElement().satisfies(change -> {
            assertThat(change.dueDate()).isEqualTo(change.paidDate());
            assertThat(change.paidDate()).isEqualTo(
                    ZonedDateTime.parse("2023-01-13T00:00:00Z"));
        });
    }

    /** The field that "was available all along and simply never crossed the boundary". */
    @Test
    void shouldPassBankTransactionId() {
        rows.giveOne(row("r1", "FBC0750C18A28987", new BigDecimal("21.99"), "2023-01-13"));

        service.importRows(instruction(100, 50));

        assertThat(cashFlowApi.imported).singleElement()
                .satisfies(change -> assertThat(change.bankTransactionId())
                        .isEqualTo(BankTransactionId.of("FBC0750C18A28987")));
    }

    @Test
    void shouldPassSelfTransferFlagAndCategory() {
        rows.giveOne(row("r1", "TXN1", new BigDecimal("500.00"), "2023-01-13").toSelfTransfer());

        service.importRows(instruction(100, 50));

        assertThat(cashFlowApi.imported).singleElement().satisfies(change -> {
            assertThat(change.selfTransfer()).isTrue();
            assertThat(change.categoryName()).isEqualTo(new CategoryName("Przelewy własne"));
        });
    }

    /** Progress the module being replaced emits to a topic nobody reads. */
    @Test
    void shouldReportProgressEveryFiftyRows() {
        rows.give(381);

        service.importRows(instruction(100, 50));

        assertThat(replies.partials).hasSize(7);
        assertThat(replies.partials).allSatisfy(reply ->
                assertThat(reply.status()).isEqualTo(StepStatus.PARTIAL));
        assertThat(replies.partials.stream()
                .map(reply -> ((ImportProgress) reply.outcome()).imported()).toList())
                .withFailMessage("progress only ever goes up")
                .isSorted();
        assertThat(((ImportProgress) replies.partials.getLast().outcome()).total()).isEqualTo(381);
    }

    @Test
    void shouldContinueAfterSingleRowFailure() {
        rows.give(381);
        cashFlowApi.breakOnBankTransactionId = BankTransactionId.of("TXN100");

        StepReply reply = service.importRows(instruction(100, 50));

        assertThat(cashFlowApi.imported).hasSize(380);
        assertThat(reply.outcome()).isInstanceOfSatisfying(RowsImported.class, imported -> {
            assertThat(imported.failed()).singleElement().satisfies(failed -> {
                assertThat(failed.rowId()).isEqualTo("r100");
                assertThat(failed.message()).isNotBlank();
            });
        });
    }

    /** Anything failed means PARTIAL, so the session says PARTIALLY_IMPORTED rather than a clean lie. */
    @Test
    void shouldReplyPartialWhenAnyRowFailed() {
        rows.give(10);
        cashFlowApi.breakOnBankTransactionId = BankTransactionId.of("TXN3");

        assertThat(service.importRows(instruction(100, 50)).status()).isEqualTo(StepStatus.PARTIAL);
    }

    /** A closed cash flow refuses everything, and will refuse again - so nothing is retried. */
    @Test
    void shouldReplyRejectedWhenCashFlowRefusesTheWholeImport() {
        rows.give(381);
        cashFlowApi.refuseEverything = true;

        StepReply reply = service.importRows(instruction(100, 50));

        assertThat(reply.status()).isEqualTo(StepStatus.REJECTED);
        assertThat(reply.failure().retryable()).isFalse();
        assertThat(cashFlowApi.imported)
                .withFailMessage("381 attempts against a cash flow that refused the first is waste")
                .isEmpty();
    }

    /** The contract is idempotent by bankTransactionId, so a resumed step must return the same ids. */
    @Test
    void shouldReturnTheSameIdsOnRetry() {
        rows.give(50);

        StepReply first = service.importRows(instruction(100, 50));
        cashFlowApi.imported.clear();
        StepReply second = service.importRows(instruction(100, 50));

        assertThat(idsOf(second)).isEqualTo(idsOf(first));
        assertThat(idsOf(second)).doesNotHaveDuplicates();
    }

    @Test
    void shouldPageWithoutLosingOrDuplicatingRows() {
        rows.give(381);

        StepReply reply = service.importRows(instruction(100, 1000));

        assertThat(rows.pagesAsked)
                .withFailMessage("381 rows at 100 a page is four full pages and a short one")
                .isGreaterThanOrEqualTo(4);
        assertThat(idsOf(reply)).hasSize(381).doesNotHaveDuplicates();
    }

    @Test
    void shouldSucceedOnAnEmptySession() {
        StepReply reply = service.importRows(instruction(100, 50));

        assertThat(reply.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(cashFlowApi.imported).isEmpty();
        assertThat(replies.partials).isEmpty();
    }

    @Test
    void shouldCarryTheStepIdTheConductorExpects() {
        rows.give(1);

        StepReply reply = service.importRows(new ImportRows(SESSION.value(),
                SESSION.value() + ":IMPORT:1", 2, CASH_FLOW, 100, 50));

        assertThat(reply.stepId()).isEqualTo(SESSION.value() + ":IMPORT:1#2");
    }

    // ————————————————————————————————————————————————————— fixtures

    private static List<String> idsOf(StepReply reply) {
        return ((RowsImported) reply.outcome()).pairs().stream()
                .map(pair -> pair.cashChangeId().id()).toList();
    }

    private static ImportRows instruction(int batchSize, int progressEvery) {
        return new ImportRows(SESSION.value(), SESSION.value() + ":IMPORT:1", 1, CASH_FLOW,
                batchSize, progressEvery);
    }

    private record Row(StagedRowView view) {

        Row toSelfTransfer() {
            return new Row(new StagedRowView(view.rowId(), view.lineNo(), view.original(),
                    view.status(), view.errors(), null, true, view.groupKey(),
                    new Resolution(new CategoryName("Przelewy własne"), null, Type.OUTFLOW,
                            ResolutionSource.SELF_TRANSFER, 100, false, "own account"),
                    null, null));
        }
    }

    private static Row row(String rowId, String bankTransactionId, BigDecimal amount, String date) {
        CanonicalRow original = new CanonicalRow(BankTransactionId.of(bankTransactionId), "Zakup", "opis", "Zakupy kartą",
                amount, "PLN", Type.OUTFLOW, LocalDate.parse(date), null, null, null, "ŻABKA", 0.92,
                PaymentMethod.CARD, TransactionClassification.MERCHANT, null, null);
        return new Row(new StagedRowView(rowId, 2, original, ValidationStatus.VALID, List.of(), null,
                false, new GroupKey("MERCHANT|ŻABKA|Zakupy kartą|OUTFLOW"),
                new Resolution(new CategoryName("Zakupy"), null, Type.OUTFLOW,
                        ResolutionSource.MAPPING, 100, false, "mapped"), null, null));
    }

    /** The row store, answering pages from a list. */
    private static final class StubRows implements IngestionRowsApi {

        private final List<StagedRowView> all = new ArrayList<>();
        private final List<RowFilter> filtersAsked = new ArrayList<>();
        private int pagesAsked;

        void give(int count) {
            for (int i = 1; i <= count; i++) {
                all.add(row("r" + i, "TXN" + i, new BigDecimal("21.99"), "2023-01-13").view());
            }
        }

        void giveOne(Row row) {
            all.add(row.view());
        }

        @Override
        public RowPage rowsOf(SessionId sessionId, RowFilter filter, int page, int size) {
            filtersAsked.add(filter);
            pagesAsked++;
            List<StagedRowView> slice = all.stream().skip((long) page * size).limit(size).toList();
            return new RowPage(slice, page, size, all.size());
        }

        @Override
        public RowCounts countsOf(SessionId sessionId) {
            return new RowCounts(all.size(), all.size(), 0, 0, all.size(), 0, 0);
        }

        @Override
        public RowPage rowsOfGroup(SessionId sessionId, GroupKey groupKey, int page, int size) {
            throw new UnsupportedOperationException("the classifier asks this, not the writer");
        }
    }

    private static final class RecordingReplies implements StepReplyPublisher {

        private final List<StepReply> partials = new ArrayList<>();

        @Override
        public void publish(StepReply reply) {
            partials.add(reply);
        }
    }

    /** Records every cash change it was given, and can be told to refuse. */
    private static final class RecordingCashFlowApi implements CashFlowModuleApi {

        private final List<HistoricalCashChange> imported = new ArrayList<>();
        private final Map<BankTransactionId, CashChangeId> issued = new LinkedHashMap<>();
        private BankTransactionId breakOnBankTransactionId;
        private boolean refuseEverything;

        @Override
        public CashChangeId importHistorical(CashFlowId cashFlowId, HistoricalCashChange change) {
            if (refuseEverything) {
                throw new CashFlowNotFoundException(cashFlowId);
            }
            if (change.bankTransactionId().equals(breakOnBankTransactionId)) {
                throw new IllegalStateException("that row would not go in");
            }
            imported.add(change);
            // Idempotent by the bank's own id, exactly as the real contract is - which is what makes
            // resuming the step safe.
            return issued.computeIfAbsent(change.bankTransactionId(),
                    id -> CashChangeId.of(String.format("CC%010d", 1000000000L + issued.size())));
        }

        @Override
        public CashFlowSkeletonView skeletonOf(CashFlowId cashFlowId) {
            throw new UnsupportedOperationException("the import does not read the skeleton");
        }

        @Override
        public boolean exists(CashFlowId cashFlowId) {
            throw new UnsupportedOperationException("the conductor asks this");
        }

        @Override
        public void createCategory(CashFlowId cashFlowId, CategoryName categoryName,
                                   CategoryName parentCategoryName, Type type, boolean isImport) {
            throw new UnsupportedOperationException("that is the PROVISION step");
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
