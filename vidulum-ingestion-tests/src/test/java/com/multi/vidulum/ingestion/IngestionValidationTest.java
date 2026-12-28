package com.multi.vidulum.ingestion;

import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_conductor.app.IngestionDto;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.common.error.ApiError;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static com.multi.vidulum.ingestion.actor.CashFlowHttpActor.NEST_IBAN;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Task T5: a bad row costs its own row, and a bad request costs the request.
 *
 * <p>Two different kinds of refusal, and keeping them apart is the whole subject. A <b>row</b> the cash
 * flow will not take is rejected and counted, while the other 402 go in and the session still reaches
 * {@code IMPORTED} - {@code PARTIALLY_IMPORTED} would be a lie about an import that did exactly what it
 * was asked. A <b>request</b> the conductor will not accept never becomes a session at all, and answers
 * with an HTTP status and an {@code ErrorCode} instead.
 *
 * <p>Both halves only show up on a running server, which is why they live here: the row verdicts come
 * from a real cash flow's import window, and the statuses come from the real exception handler.
 *
 * @see <a href="file:../../../../../../../docs/features-backlog/ingestion-conductor-design/09-ingestion-tests.md">specification 09 §B</a>
 */
@DisplayName("T5: a row that cannot go in does not stop the statement, and a request that cannot start never becomes a session")
@TestPropertySource(properties = "vidulum.ingestion.step.transport=kafka")
class IngestionValidationTest extends IngestionIntegrationTest {

    private static final Duration PATIENCE = Duration.ofMinutes(2);

    /** The statement's own span: the fixture runs 2023-01 … 2025-12 and the clock sits in 2026-01. */
    private static final String STATEMENT_STARTS = "2023-01";

    // ———————————————————————————————————————————————— a row costs its own row

    @Test
    @DisplayName("Rows outside the import window are rejected one by one and the rest of the statement goes in")
    void shouldRejectRowsOutsideImportWindowAndImportTheRest() {
        registerAndAuthenticate();
        waitForKafkaListeners();

        String cashFlowId = aCashFlowStartingWhereTheStatementDoes();
        byte[] csv = statementPlus(
                row("TOO-EARLY-1", "2022-11-04", "120.00"),
                row("TOO-EARLY-2", "2022-12-30", "35.50"),
                row("TOO-EARLY-3", "2021-07-19", "9.99"),
                row("TOO-EARLY-4", "2022-01-01", "1000.00"),
                row("FUTURE-1", "2026-06-01", "77.00"),
                row("FUTURE-2", "2027-01-15", "250.00"));

        String sessionId = ingestion.start(cashFlowId, csv, "nest-with-bad-rows.csv", "AUTOPILOT")
                .getBody().sessionId();
        IngestionDto.IngestionSessionJson finished =
                ingestion.awaitPhase(sessionId, IngestionPhase.IMPORTED, PATIENCE);

        assertThat(finished.counters().total())
                .as("every row was read, including the six that will not be taken")
                .isEqualTo(408);
        assertThat(finished.counters().rejected())
                .as("four before startPeriod and two in the future, judged one at a time")
                .isEqualTo(6);
        assertThat(finished.counters().imported())
                .as("and the statement itself was unaffected")
                .isEqualTo(402);

        assertThat(finished.phase())
                .withFailMessage("a rejected row is not a partial import - the import did what it was "
                        + "asked and the owner has six rows to look at, not a broken session")
                .isEqualTo(IngestionPhase.IMPORTED);
        assertThat(finished.failure())
                .as("nothing failed; six rows were refused, which is a different thing")
                .isNull();
    }

    /**
     * The same six rows, judged against a wider window - which is how this proves <b>why</b> they were
     * refused.
     *
     * <p>The test above asserts that six rows were rejected; it cannot assert what for, because per-row
     * reasons are not on the session view - they live in the step's reply and reach a screen through
     * {@code GET /rows}, which is task {@code S11}. A count alone would pass just as happily if those
     * six had been refused for a bad account number or an unparseable amount.
     *
     * <p>So the reason is established by difference instead: move {@code startPeriod} back to 2021-01
     * and the four early rows go in, while the two dated in the future still cannot - the clock is
     * frozen at 2026-01-15 and no cash flow accepts a transaction that has not happened. Nothing but
     * the import window changed between the two runs, so nothing but the import window can explain it.
     */
    @Test
    @DisplayName("The four early rows go in once the window reaches them, and the future ones still do not")
    void shouldRejectRowsOnlyBecauseOfTheWindow() {
        registerAndAuthenticate();
        waitForKafkaListeners();

        ResponseEntity<String> created = cashFlow.createWithHistory(userId, "T5 wider window",
                "2021-01", Money.of(new BigDecimal("863.94"), "PLN"), NEST_IBAN);
        String cashFlowId = created.getBody().replace("\"", "");

        byte[] csv = statementPlus(
                row("TOO-EARLY-1", "2022-11-04", "120.00"),
                row("TOO-EARLY-2", "2022-12-30", "35.50"),
                row("TOO-EARLY-3", "2021-07-19", "9.99"),
                row("TOO-EARLY-4", "2022-01-01", "1000.00"),
                row("FUTURE-1", "2026-06-01", "77.00"),
                row("FUTURE-2", "2027-01-15", "250.00"));

        String sessionId = ingestion.start(cashFlowId, csv, "nest-wider-window.csv", "AUTOPILOT")
                .getBody().sessionId();
        IngestionDto.IngestionSessionJson finished =
                ingestion.awaitPhase(sessionId, IngestionPhase.IMPORTED, PATIENCE);

        assertThat(finished.counters().rejected())
                .withFailMessage("only the two future rows should be left refused - if this is still 6, "
                        + "the rows were being refused for something other than the import window")
                .isEqualTo(2);
        assertThat(finished.counters().imported())
                .as("402 from the statement plus the four the window now reaches")
                .isEqualTo(406);
    }

    // ———————————————————————————————————————————————— a statement already seen

    @Test
    @DisplayName("A statement exported twice imports once, and every duplicate names the cash change it already became")
    void shouldSkipRowsAlreadyImported() {
        registerAndAuthenticate();
        waitForKafkaListeners();

        String cashFlowId = aCashFlowStartingWhereTheStatementDoes();

        String first = ingestion.start(cashFlowId, goldenCanonicalCsv(), "nest.csv", "AUTOPILOT")
                .getBody().sessionId();
        ingestion.awaitPhase(first, IngestionPhase.IMPORTED, PATIENCE);

        // Re-exported, not re-uploaded: identical transactions, different bytes. The same bytes would
        // come back as the same session (see the next test), so this is the only shape in which the
        // duplicate check can be reached at all.
        String second = ingestion.start(cashFlowId, theSameStatementReExported(),
                "nest-again.csv", "AUTOPILOT").getBody().sessionId();
        assertThat(second)
                .as("a different file is a different session")
                .isNotEqualTo(first);

        IngestionDto.IngestionSessionJson finished =
                ingestion.awaitPhase(second, IngestionPhase.IMPORTED, PATIENCE);

        assertThat(finished.counters().duplicate())
                .as("the cash flow has seen all 402 of these before")
                .isEqualTo(402);
        assertThat(finished.counters().imported())
                .as("so nothing was written the second time")
                .isZero();
    }

    @Test
    @DisplayName("The same bytes uploaded twice answer with the same session instead of starting a second one")
    void shouldReturnTheSameSessionForTheSameFileUploadedTwice() {
        registerAndAuthenticate();
        waitForKafkaListeners();

        String cashFlowId = aCashFlowStartingWhereTheStatementDoes();

        String first = ingestion.start(cashFlowId, goldenCanonicalCsv(), "nest.csv", "AUTOPILOT")
                .getBody().sessionId();
        // A different filename on purpose: the fingerprint is of the statement, not of what the browser
        // called it, so renaming a file does not buy a second import of the same transactions.
        ResponseEntity<IngestionDto.StartedIngestionJson> again =
                ingestion.start(cashFlowId, goldenCanonicalCsv(), "nest-renamed.csv", "AUTOPILOT");

        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(again.getBody().sessionId())
                .as("an owner who clicks twice gets one import, not two")
                .isEqualTo(first);
        assertThat(ingestion.sessionsOf(cashFlowId).getBody())
                .as("and the cash flow holds one session, not two")
                .hasSize(1);
    }

    // ———————————————————————————————————————————————— a request costs the request

    @Test
    @DisplayName("A second concurrent session for a cash flow in SETUP is refused with 409")
    void shouldRefuseSecondConcurrentSessionForCashFlowInSetup() {
        registerAndAuthenticate();
        waitForKafkaListeners();

        String cashFlowId = aCashFlowStartingWhereTheStatementDoes();
        ingestion.start(cashFlowId, goldenCanonicalCsv(), "nest.csv", "AUTOPILOT");

        // Why this matters in SETUP and not later: compensation is rollbackImport, which discards
        // everything the import put into the cash flow - so one session's undo would take the other
        // session's rows with it.
        ResponseEntity<ApiError> refused = ingestion.startExpectingError(
                cashFlowId, theSameStatementReExported(), "another.csv", "AUTOPILOT");

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(refused.getBody().code()).isEqualTo("INGESTION_SESSION_ALREADY_ACTIVE");
    }

    @Test
    @DisplayName("An unknown cash flow answers 404 and no session is created")
    void shouldAnswerNotFoundForUnknownCashFlow() {
        registerAndAuthenticate();
        waitForKafkaListeners();

        String unknown = "CF99999999";

        ResponseEntity<ApiError> refused =
                ingestion.startExpectingError(unknown, goldenCanonicalCsv(), "nest.csv", "AUTOPILOT");

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(refused.getBody().code()).isEqualTo("CASHFLOW_NOT_FOUND");
        assertThat(ingestion.sessionsOf(unknown).getBody())
                .as("the refusal happened before anything was written")
                .isEmpty();
    }

    /**
     * Task M8's own definition of done: Pekao's statement into Nest's cash flow is a refusal.
     *
     * <p><b>This is the import that used to succeed in silence.</b> The two fixtures overlap for the
     * whole of 2025, so every date was inside the window, categories were created, 791 cash changes
     * went in - and the only complaint arrived at balance attestation, long after the money was there
     * and with nothing pointing at the cause.
     *
     * <p>The refusal is whole-session and arrives before a single row is written, because a statement
     * from another account is not a file with bad rows - it is the wrong file.
     */
    @Test
    @DisplayName("A statement from another bank account is refused before a single row is written")
    void shouldRefuseAStatementThatBelongsToAnotherAccount() {
        registerAndAuthenticate();
        waitForKafkaListeners();

        String cashFlowId = aCashFlowStartingWhereTheStatementDoes();

        String sessionId = ingestion.start(cashFlowId, cardHeavyCanonicalCsv(),
                "pekao-canonical.csv", "AUTOPILOT").getBody().sessionId();

        IngestionDto.IngestionSessionJson refused =
                ingestion.awaitPhase(sessionId, IngestionPhase.FAILED, PATIENCE);

        assertThat(refused.failure()).isNotNull();
        assertThat(refused.failure().code())
                .isEqualTo("INGESTION_STATEMENT_ACCOUNT_MISMATCH");
        assertThat(refused.failure().retryable())
                .as("retrying will not make this file belong to this cash flow")
                .isFalse();
        assertThat(refused.failure().message())
                .as("both numbers, because only the owner can tell which of the two is the mistake")
                .contains("PL98124014441111001078171074")
                .contains("PL93187010452083105656550001");

        assertThat(refused.counters().valid() + refused.counters().duplicate())
                .withFailMessage("nothing was staged - the refusal came before the rows")
                .isZero();
    }

    // ———————————————————————————————————————————————— fixtures

    private String aCashFlowStartingWhereTheStatementDoes() {
        ResponseEntity<String> created = cashFlow.createWithHistory(userId, "T5 validation",
                STATEMENT_STARTS, Money.of(new BigDecimal("863.94"), "PLN"), NEST_IBAN);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        return created.getBody().replace("\"", "");
    }

    /** The golden statement with extra rows appended, header untouched. */
    private byte[] statementPlus(String... extraRows) {
        StringBuilder csv = new StringBuilder(new String(goldenCanonicalCsv(), StandardCharsets.UTF_8));
        if (csv.charAt(csv.length() - 1) != '\n') {
            csv.append('\n');
        }
        for (String row : extraRows) {
            csv.append(row).append('\n');
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * The same 402 transactions, different bytes - a statement exported a second time.
     *
     * <p>Reversing the data rows is enough and is also realistic: banks export newest-first or
     * oldest-first depending on where you click. What matters is that the fingerprint differs while
     * every {@code bankTransactionId} is one the cash flow already holds.
     */
    private byte[] theSameStatementReExported() {
        List<String> lines = new ArrayList<>(
                List.of(new String(goldenCanonicalCsv(), StandardCharsets.UTF_8).split("\\R")));
        String header = lines.remove(0);
        java.util.Collections.reverse(lines);

        StringBuilder csv = new StringBuilder(header).append('\n');
        lines.forEach(line -> csv.append(line).append('\n'));
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** One canonical row, in the fixture's own 17-column order. */
    private static String row(String id, String date, String amount) {
        return String.join(",",
                id,                                  // bankTransactionId
                "Out of window " + id,               // name
                "a row the cash flow will refuse",   // description
                "Opłaty i prowizje",                 // bankCategory
                amount,                              // amount
                "PLN",                               // currency
                "OUTFLOW",                           // type
                date,                                // operationDate
                date,                                // bookingDate
                NEST_IBAN,                        // sourceAccountNumber
                "",                                  // targetAccountNumber
                "",                                  // merchant
                "",                                  // merchantConfidence
                "OTHER",                             // paymentMethod
                "BANK_FEE",                          // classification
                "out of the import window",           // classificationReason
                "");                                 // location
    }
}
