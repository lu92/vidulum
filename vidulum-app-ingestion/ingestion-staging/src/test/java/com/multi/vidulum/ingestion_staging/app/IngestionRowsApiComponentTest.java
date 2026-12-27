package com.multi.vidulum.ingestion_staging.app;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_canonical.PaymentMethod;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import com.multi.vidulum.ingestion_staging.api.RowCounts;
import com.multi.vidulum.ingestion_staging.api.RowFilter;
import com.multi.vidulum.ingestion_staging.api.RowPage;
import com.multi.vidulum.ingestion_staging.api.StagedRowView;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;
import com.multi.vidulum.ingestion_staging.domain.DomainIngestionRowRepository;
import com.multi.vidulum.ingestion_staging.domain.IngestionRowEntity;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The read-only contract, answered by the real implementation over an in-memory store.
 *
 * <p>Component level from CLAUDE.md: no Spring, real collaborators, one map. What it cannot answer -
 * whether the indexes exist and whether the TTL fires - is task T8 on a running Mongo.
 */
@DisplayName("The row contract pages, counts and filters without leaking storage")
class IngestionRowsApiComponentTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    private static final SessionId SESSION = SessionId.of("ING-7f3a9c21");
    private static final SessionId OTHER = SessionId.of("ING-other");

    private InMemoryRows repository;
    private IngestionRowsApiImpl rows;

    @BeforeEach
    void setUp() {
        repository = new InMemoryRows();
        rows = new IngestionRowsApiImpl(repository);
    }

    /** 402 rows: 381 valid, 15 duplicates, 6 rejected - the shape of the measured statement. */
    @BeforeEach
    void givenAStagedStatement() {
        List<IngestionRowEntity> staged = new ArrayList<>();
        for (int line = 2; line <= 382; line++) {
            staged.add(row(SESSION, line, ValidationStatus.VALID, null, null));
        }
        for (int line = 383; line <= 397; line++) {
            staged.add(row(SESSION, line, ValidationStatus.DUPLICATE, "CC1000000001", null));
        }
        for (int line = 398; line <= 403; line++) {
            staged.add(row(SESSION, line, ValidationStatus.REJECTED, null, null));
        }
        staged.add(row(OTHER, 2, ValidationStatus.VALID, null, null));
        repository.saveAll(staged);
    }

    @Test
    void shouldCountEverySessionOfItsOwnRowsOnly() {
        RowCounts counts = rows.countsOf(SESSION);

        assertThat(counts).usingRecursiveComparison()
                .isEqualTo(new RowCounts(402, 381, 15, 6, 0, 0, 0));
        assertThat(counts.countersAgree())
                .withFailMessage("the invariant worth asserting instead of absolute numbers")
                .isTrue();
        assertThat(counts.unresolved()).isEqualTo(381);
        assertThat(rows.countsOf(OTHER).total())
                .withFailMessage("another session's rows are not this session's")
                .isEqualTo(1);
    }

    @Test
    void shouldPageWithoutLosingOrRepeatingARow() {
        List<String> seen = new ArrayList<>();
        long total = 0;
        for (int page = 0; page < 5; page++) {
            RowPage fetched = rows.rowsOf(SESSION, RowFilter.all(), page, 100);
            total = fetched.total();
            fetched.rows().forEach(row -> seen.add(row.rowId()));
        }

        assertThat(total).isEqualTo(402);
        assertThat(seen).hasSize(402).doesNotHaveDuplicates();
        assertThat(rows.rowsOf(SESSION, RowFilter.all(), 0, 100).hasMore()).isTrue();
        assertThat(rows.rowsOf(SESSION, RowFilter.all(), 4, 100).hasMore()).isFalse();
    }

    @Test
    void shouldReturnOnlyWhatTheFilterAsksFor() {
        assertThat(rows.rowsOf(SESSION, RowFilter.valid(), 0, 500).total()).isEqualTo(381);
        assertThat(rows.rowsOf(SESSION, RowFilter.duplicates(), 0, 500).total()).isEqualTo(15);
        assertThat(rows.rowsOf(SESSION, RowFilter.rejected(), 0, 500).total()).isEqualTo(6);
        assertThat(rows.rowsOf(SESSION, RowFilter.rejected(), 0, 500).rows())
                .allSatisfy(row -> assertThat(row.status()).isEqualTo(ValidationStatus.REJECTED));
    }

    /** A duplicate names the existing cash change, so the owner can click it and see for themselves. */
    @Test
    void shouldCarryTheCollidingCashChangeOnDuplicates() {
        RowPage duplicates = rows.rowsOf(SESSION, RowFilter.duplicates(), 0, 500);

        assertThat(duplicates.rows()).allSatisfy(row ->
                assertThat(row.duplicateOfCashChangeId()).isEqualTo("CC1000000001"));
    }

    @Test
    void shouldReturnRowsOfOneGroupOnly() {
        repository.saveAll(List.of(
                row(SESSION, 500, ValidationStatus.VALID, null, "CLASS|BANK_FEE"),
                row(SESSION, 501, ValidationStatus.VALID, null, "CLASS|BANK_FEE"),
                row(SESSION, 502, ValidationStatus.VALID, null, "MERCHANT|ŻABKA|Zakupy|OUTFLOW")));

        RowPage fees = rows.rowsOfGroup(SESSION, new GroupKey("CLASS|BANK_FEE"), 0, 100);

        assertThat(fees.total()).isEqualTo(2);
        assertThat(fees.rows()).extracting(StagedRowView::groupKey)
                .allSatisfy(key -> assertThat(key.value()).isEqualTo("CLASS|BANK_FEE"));
    }

    @Test
    void shouldCountResolvedAndImportedRowsSeparately() {
        repository.saveAll(List.of(
                resolvedRow(600, null),
                resolvedRow(601, "CC1000000002"),
                failedRow(602)));

        RowCounts counts = rows.countsOf(SESSION);

        assertThat(counts.resolved()).isEqualTo(2);
        assertThat(counts.imported()).isEqualTo(1);
        assertThat(counts.failedToImport()).isEqualTo(1);
    }

    /** Three answers, not two - the reason the two flags are boxed rather than primitive. */
    @Test
    void shouldTreatANullFlagAsEither() {
        repository.saveAll(List.of(resolvedRow(700, "CC1000000003")));

        RowFilter unresolvedOnly = new RowFilter(java.util.EnumSet.of(ValidationStatus.VALID),
                false, null);
        RowFilter importedOnly = RowFilter.importedOnly();

        assertThat(rows.rowsOf(SESSION, unresolvedOnly, 0, 500).rows())
                .allSatisfy(row -> assertThat(row.isResolved()).isFalse());
        assertThat(rows.rowsOf(SESSION, importedOnly, 0, 500).rows())
                .allSatisfy(row -> assertThat(row.isImported()).isTrue());
    }

    @Test
    void shouldAnswerEmptyForASessionWithNoRows() {
        RowPage none = rows.rowsOf(SessionId.of("ING-nothing"), RowFilter.all(), 0, 100);

        assertThat(none.rows()).isEmpty();
        assertThat(none.total()).isZero();
        assertThat(rows.countsOf(SessionId.of("ING-nothing"))).usingRecursiveComparison()
                .isEqualTo(RowCounts.none());
    }

    @Test
    void shouldTreatANullFilterAsEverything() {
        assertThat(rows.rowsOf(SESSION, null, 0, 500).total()).isEqualTo(402);
    }

    @Test
    void shouldDiscardOnlyItsOwnSessionsRows() {
        long removed = repository.deleteBySession(SESSION);

        assertThat(removed).isEqualTo(402);
        assertThat(rows.countsOf(SESSION).total()).isZero();
        assertThat(rows.countsOf(OTHER).total())
                .withFailMessage("compensating one session must not empty another")
                .isEqualTo(1);
    }

    // ————————————————————————————————————————————————————— fixtures

    private static IngestionRowEntity row(SessionId session, int line, ValidationStatus status,
                                          String duplicateOf, String groupKey) {
        return IngestionRowEntity.builder()
                .rowId(session.value() + "-" + line)
                .sessionId(session.value())
                .cashFlowId("CF10000001")
                .lineNo(line)
                .original(canonicalRow(line))
                .status(status)
                .duplicateOfCashChangeId(duplicateOf)
                .groupKey(groupKey)
                .createdAt(NOW)
                .expiresAt(NOW.plusSeconds(86_400))
                .build();
    }

    private static IngestionRowEntity resolvedRow(int line, String cashChangeId) {
        return row(SESSION, line, ValidationStatus.VALID, null, "CLASS|BANK_FEE").toBuilder()
                .resolution(new Resolution(new CategoryName("Opłaty"), null, Type.OUTFLOW,
                        ResolutionSource.CLASSIFICATION, 100, false, "the word settles it"))
                .cashChangeId(cashChangeId)
                .build();
    }

    private static IngestionRowEntity failedRow(int line) {
        return row(SESSION, line, ValidationStatus.VALID, null, "CLASS|BANK_FEE").toBuilder()
                .importError("cash flow refused it")
                .build();
    }

    private static CanonicalRow canonicalRow(int line) {
        return new CanonicalRow(BankTransactionId.of("TXN" + line), "Zakup " + line, null, "Zakupy kartą",
                new BigDecimal("21.99"), "PLN", Type.OUTFLOW, LocalDate.parse("2025-12-31"), null,
                null, null, "ŻABKA", 0.92, PaymentMethod.CARD, TransactionClassification.MERCHANT,
                null, null);
    }

    /** The repository in a map, ordered by line the way the Mongo one sorts. */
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
                                                      Collection<ValidationStatus> statuses,
                                                      int page, int size) {
            return ofSession(sessionId)
                    .filter(row -> statuses.contains(row.getStatus()))
                    .sorted(Comparator.comparingInt(IngestionRowEntity::getLineNo))
                    .skip((long) page * size)
                    .limit(size)
                    .toList();
        }

        @Override
        public long countBySession(SessionId sessionId, Collection<ValidationStatus> statuses) {
            return ofSession(sessionId).filter(row -> statuses.contains(row.getStatus())).count();
        }

        @Override
        public List<IngestionRowEntity> findByGroup(SessionId sessionId, String groupKey, int page,
                                                    int size) {
            return ofSession(sessionId)
                    .filter(row -> groupKey.equals(row.getGroupKey()))
                    .sorted(Comparator.comparingInt(IngestionRowEntity::getLineNo))
                    .skip((long) page * size)
                    .limit(size)
                    .toList();
        }

        @Override
        public long countByGroup(SessionId sessionId, String groupKey) {
            return ofSession(sessionId).filter(row -> groupKey.equals(row.getGroupKey())).count();
        }

        @Override
        public List<IngestionRowEntity> findAllBySession(SessionId sessionId) {
            return ofSession(sessionId).toList();
        }

        @Override
        public long deleteBySession(SessionId sessionId) {
            List<String> doomed = ofSession(sessionId).map(IngestionRowEntity::getRowId).toList();
            doomed.forEach(rows::remove);
            return doomed.size();
        }

        private java.util.stream.Stream<IngestionRowEntity> ofSession(SessionId sessionId) {
            return rows.values().stream()
                    .filter(row -> row.getSessionId().equals(sessionId.value()));
        }
    }
}
