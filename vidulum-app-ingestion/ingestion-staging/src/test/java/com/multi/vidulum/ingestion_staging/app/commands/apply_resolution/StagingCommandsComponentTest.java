package com.multi.vidulum.ingestion_staging.app.commands.apply_resolution;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_canonical.PaymentMethod;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import com.multi.vidulum.ingestion_conductor.api.ImportMarked;
import com.multi.vidulum.ingestion_conductor.api.ResolutionApplied;
import com.multi.vidulum.ingestion_conductor.api.RowsDiscarded;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.StepStatus;
import com.multi.vidulum.ingestion_conductor.api.saga.apply_resolution.ApplyResolution;
import com.multi.vidulum.ingestion_conductor.api.saga.discard_rows.DiscardRows;
import com.multi.vidulum.ingestion_conductor.api.saga.mark_imported.MarkImported;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;
import com.multi.vidulum.ingestion_staging.app.commands.discard_rows.DiscardRowsService;
import com.multi.vidulum.ingestion_staging.app.commands.mark_imported.MarkImportedService;
import com.multi.vidulum.ingestion_staging.app.commands.InMemoryIngestionRows;
import com.multi.vidulum.ingestion_staging.domain.IngestionRowEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The three things the row store is told to do after the decisions are made.
 *
 * <p>Together they are what turns a handful of answers into a categorised statement and, if it goes
 * wrong, back into nothing: {@code APPLY_RESOLUTION} multiplies one decision across a group's rows,
 * {@code MARK_IMPORTED} records which row became which cash change, {@code DISCARD_ROWS} removes a
 * session's copy once a compensation has undone everything else.
 *
 * <p>One test class for three steps because they share a precondition - rows already validated and
 * grouped - and testing them apart would mean building that three times.
 */
@DisplayName("Resolutions reach the rows, imports are recorded, and a discard takes only its own session")
class StagingCommandsComponentTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    private static final SessionId SESSION = SessionId.of("ING-7f3a9c21");
    private static final SessionId SOMEBODY_ELSE = SessionId.of("ING-0000beef");

    private static final GroupKey ZABKA = GroupKey.ofMerchant("ŻABKA", "Zakupy kartą", Type.OUTFLOW);
    private static final GroupKey ORLEN = GroupKey.ofMerchant("ORLEN", "Paliwo", Type.OUTFLOW);

    private InMemoryIngestionRows repository;
    private ApplyResolutionService apply;
    private MarkImportedService mark;
    private DiscardRowsService discard;

    @BeforeEach
    void setUp() {
        repository = new InMemoryIngestionRows();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        apply = new ApplyResolutionService(repository, clock);
        mark = new MarkImportedService(repository, clock);
        discard = new DiscardRowsService(repository, clock);
    }

    // ——————————————————————————————————————————————————— apply

    /** One decision per group, however many rows the group turned out to have. */
    @Test
    void shouldCarryOneDecisionOntoEveryRowOfItsGroup() {
        store(rows(SESSION, ZABKA, 7, ValidationStatus.VALID));
        store(rows(SESSION, ORLEN, 3, ValidationStatus.VALID));

        ResolutionApplied outcome = (ResolutionApplied) apply.apply(instruction(Map.of(
                ZABKA, resolution("Zakupy codzienne"),
                ORLEN, resolution("Paliwo")))).outcome();

        assertThat(outcome.rowsResolved()).isEqualTo(10);
        assertThat(outcome.rowsStillUnresolved()).isZero();
        assertThat(repository.stored().values())
                .allSatisfy(row -> assertThat(row.isResolved()).isTrue());
    }

    /**
     * A duplicate and a rejected row get no category, and are not counted as still waiting for one.
     *
     * <p>Neither is going into the cash flow, so a decision about it would be a decision about nothing -
     * and counting it as unresolved would make the step look incomplete forever.
     */
    @Test
    void shouldLeaveDuplicatesAndRejectedRowsWithoutACategory() {
        store(rows(SESSION, ZABKA, 2, ValidationStatus.VALID));
        store(rows(SESSION, ZABKA, 3, ValidationStatus.DUPLICATE));
        store(rows(SESSION, ZABKA, 1, ValidationStatus.REJECTED));

        ResolutionApplied outcome = (ResolutionApplied) apply.apply(
                instruction(Map.of(ZABKA, resolution("Zakupy codzienne")))).outcome();

        assertThat(outcome.rowsResolved()).isEqualTo(2);
        assertThat(outcome.rowsStillUnresolved()).isZero();
        assertThat(repository.stored().values().stream().filter(IngestionRowEntity::isResolved))
                .hasSize(2);
    }

    /** A group nobody decided about stays open, and the step says how many rows that is. */
    @Test
    void shouldReportRowsOfGroupsNobodyDecidedAbout() {
        store(rows(SESSION, ZABKA, 4, ValidationStatus.VALID));
        store(rows(SESSION, ORLEN, 6, ValidationStatus.VALID));

        ResolutionApplied outcome = (ResolutionApplied) apply.apply(
                instruction(Map.of(ZABKA, resolution("Zakupy codzienne")))).outcome();

        assertThat(outcome.rowsResolved()).isEqualTo(4);
        assertThat(outcome.rowsStillUnresolved()).isEqualTo(6);
    }

    /** Another session's rows are not this instruction's to touch, whatever their group key. */
    @Test
    void shouldNotTouchAnotherSessionsRows() {
        store(rows(SESSION, ZABKA, 2, ValidationStatus.VALID));
        store(rows(SOMEBODY_ELSE, ZABKA, 5, ValidationStatus.VALID));

        apply.apply(instruction(Map.of(ZABKA, resolution("Zakupy codzienne"))));

        assertThat(resolvedOf(SOMEBODY_ELSE))
                .withFailMessage("two imports into one cash flow can be in flight at once")
                .isZero();
        assertThat(resolvedOf(SESSION)).isEqualTo(2);
    }

    /** Applying twice is applying once - a redelivered instruction must not double anything. */
    @Test
    void shouldBeIdempotent() {
        store(rows(SESSION, ZABKA, 4, ValidationStatus.VALID));
        Map<GroupKey, Resolution> decisions = Map.of(ZABKA, resolution("Zakupy codzienne"));

        apply.apply(instruction(decisions));
        ResolutionApplied second = (ResolutionApplied) apply.apply(instruction(decisions)).outcome();

        assertThat(second.rowsResolved()).isEqualTo(4);
        assertThat(repository.stored()).hasSize(4);
    }

    // ——————————————————————————————————————————————————— mark

    @Test
    void shouldRecordWhichRowBecameWhichCashChange() {
        store(rows(SESSION, ZABKA, 3, ValidationStatus.VALID));
        List<String> rowIds = List.copyOf(repository.stored().keySet());

        ImportMarked outcome = (ImportMarked) mark.mark(new MarkImported(SESSION.value(),
                SESSION.value() + ":MARK_IMPORTED:1", 1,
                List.of(pair(rowIds.get(0), "CC1000000001"),
                        pair(rowIds.get(1), "CC1000000002")))).outcome();

        assertThat(outcome.count()).isEqualTo(2);
        assertThat(repository.stored().get(rowIds.get(0)).getCashChangeId()).isEqualTo("CC1000000001");
        assertThat(repository.stored().get(rowIds.get(2)).isImported()).isFalse();
    }

    /**
     * A pair naming a row this session does not hold is skipped, and the step still succeeds.
     *
     * <p>By the time MARK_IMPORTED runs the money is already in the cash flow. Failing the step over a
     * row the store cannot find would make the saga compensate a successful import.
     */
    @Test
    void shouldSkipAnUnknownRowWithoutFailing() {
        store(rows(SESSION, ZABKA, 1, ValidationStatus.VALID));
        String known = repository.stored().keySet().iterator().next();

        var reply = mark.mark(new MarkImported(SESSION.value(), SESSION.value() + ":MARK_IMPORTED:1", 1,
                List.of(pair(known, "CC1000000001"), pair("ING-0000beef:nope", "CC1000000002"))));

        assertThat(reply.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(((ImportMarked) reply.outcome()).count())
                .as("one marked, one unknown - the count is what was actually written")
                .isEqualTo(1);
    }

    /** Marking an already-marked row changes nothing, so a retried step is safe. */
    @Test
    void shouldBeIdempotentWhenMarkingTwice() {
        store(rows(SESSION, ZABKA, 1, ValidationStatus.VALID));
        String rowId = repository.stored().keySet().iterator().next();
        MarkImported instruction = new MarkImported(SESSION.value(),
                SESSION.value() + ":MARK_IMPORTED:1", 1, List.of(pair(rowId, "CC1000000001")));

        mark.mark(instruction);
        mark.mark(instruction);

        assertThat(repository.stored().get(rowId).getCashChangeId()).isEqualTo("CC1000000001");
    }

    // ——————————————————————————————————————————————————— discard

    @Test
    void shouldDiscardOnlyItsOwnSessionsRows() {
        store(rows(SESSION, ZABKA, 4, ValidationStatus.VALID));
        store(rows(SOMEBODY_ELSE, ORLEN, 3, ValidationStatus.VALID));

        RowsDiscarded outcome = (RowsDiscarded) discard.discard(new DiscardRows(SESSION.value(),
                SESSION.value() + ":DISCARD_ROWS:1", 1)).outcome();

        assertThat(outcome.count()).isEqualTo(4);
        assertThat(repository.stored()).hasSize(3);
        assertThat(repository.findAllBySession(SOMEBODY_ELSE)).hasSize(3);
    }

    /** Discarding a session whose rows have already gone answers zero, not an error. */
    @Test
    void shouldDiscardNothingTwiceWithoutComplaining() {
        store(rows(SESSION, ZABKA, 2, ValidationStatus.VALID));

        discard.discard(new DiscardRows(SESSION.value(), SESSION.value() + ":DISCARD_ROWS:1", 1));
        var reply = discard.discard(new DiscardRows(SESSION.value(),
                SESSION.value() + ":DISCARD_ROWS:1", 2));

        assertThat(reply.status()).isEqualTo(StepStatus.SUCCEEDED);
        assertThat(((RowsDiscarded) reply.outcome()).count()).isZero();
    }

    // ——————————————————————————————————————————————————— fixtures

    private ApplyResolution instruction(Map<GroupKey, Resolution> decisions) {
        return new ApplyResolution(SESSION.value(), SESSION.value() + ":APPLY_RESOLUTION:1", 1,
                decisions);
    }

    private void store(List<IngestionRowEntity> rows) {
        repository.saveAll(rows);
    }

    private long resolvedOf(SessionId sessionId) {
        return repository.findAllBySession(sessionId).stream()
                .filter(IngestionRowEntity::isResolved)
                .count();
    }

    private static List<IngestionRowEntity> rows(SessionId sessionId, GroupKey group, int count,
                                                 ValidationStatus status) {
        return java.util.stream.IntStream.range(0, count)
                .mapToObj(index -> IngestionRowEntity.builder()
                        .rowId(sessionId.value() + ":" + group.value() + ":" + status + ":" + index)
                        .sessionId(sessionId.value())
                        .cashFlowId("CF10000001")
                        .lineNo(index + 2)
                        .original(row(index))
                        .status(status)
                        .groupKey(group.value())
                        .createdAt(NOW)
                        .expiresAt(NOW.plusSeconds(24 * 3600))
                        .build())
                .toList();
    }

    private static CanonicalRow row(int index) {
        return new CanonicalRow(BankTransactionId.of("TXN" + index), "ZABKA NYSA " + index, "card payment", "Zakupy kartą",
                new BigDecimal("21.99"), "PLN", Type.OUTFLOW,
                LocalDate.of(2025, 6, 15), LocalDate.of(2025, 6, 15),
                "PL61109010140000071219812874", null, "ŻABKA", 0.95, PaymentMethod.CARD,
                TransactionClassification.MERCHANT, "looks like a shop", "Nysa");
    }

    private static Resolution resolution(String category) {
        return new Resolution(new CategoryName(category), null, Type.OUTFLOW,
                ResolutionSource.FALLBACK, 100, true, "fallback for the first end-to-end import");
    }

    private static ImportedPair pair(String rowId, String cashChangeId) {
        return new ImportedPair(rowId, BankTransactionId.of("TXN"), CashChangeId.of(cashChangeId));
    }
}
