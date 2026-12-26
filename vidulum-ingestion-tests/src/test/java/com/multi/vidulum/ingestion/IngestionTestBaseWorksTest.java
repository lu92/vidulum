package com.multi.vidulum.ingestion;

import com.multi.vidulum.common.Money;
import com.multi.vidulum.config.FixedClockConfig;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.app.IngestionDto;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

import static com.multi.vidulum.ingestion.actor.CashFlowHttpActor.FIXTURE_IBAN;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Does the base actually work - and it is the only test this task delivers.
 *
 * <p>T1 builds the ground twelve test classes will stand on; without one test exercising it, "the
 * module compiles" would be the only evidence that any of it runs. So this walks the base end to end:
 * containers, context, JWT, the clock, the fixtures, the cleaners, the actors and one real request
 * that reaches the saga - and asserts nothing about the import itself, which belongs to T3 and after.
 *
 * <p><b>What it deliberately does not do:</b> wait for a finished import. Nine of the twelve sockets
 * have no worker, so a flow started today gets as far as RESOLVE and stops, waiting for a reply nobody
 * will send. A test asserting {@code IMPORTED} would hang for its whole timeout and then blame this
 * module for work that has not been written.
 *
 * <h2>Why this class runs on Kafka</h2>
 *
 * <p>The first run of it answered <b>500</b>, and the reason is worth keeping: in process a dispatch is
 * a method call, so the whole saga runs on the request thread - and the local dispatcher is written to
 * fail loudly for an absent worker ("nothing answers RESOLVE in this process"). That exception came
 * back as the HTTP response. Both halves of that are correct and neither is this module's to change:
 * failing loudly beats a message vanishing, and the workers genuinely do not exist yet.
 *
 * <p>On Kafka a dispatch is a publish. The POST answers 202 as the endpoint promises, the instruction
 * sits on {@code ingestion.cmd.resolve} with nobody consuming it, and the session stays where it got
 * to - which is exactly what the design says should happen to an unanswered step until the recovery
 * scheduler ({@code W3}) picks it up. So this also exercises {@code S12}'s wiring for real: topics
 * created, producer configured, reply listener subscribed.
 */
@DisplayName("The ingestion test base starts a real system and reaches the saga")
@TestPropertySource(properties = "vidulum.ingestion.step.transport=kafka")
class IngestionTestBaseWorksTest extends IngestionIntegrationTest {

    @Autowired
    private Clock clock;

    /**
     * The clock is after the data, which is the one setting in this module that is a decision.
     *
     * <p>Asserted rather than trusted: the Pekao fixture runs to 2026-01-09, {@code ImportWindow}
     * rejects anything in the future, and a clock copied from the cashflow module's 2022-01-01 would
     * turn every row into a rejection - every assertion about rejection handling would pass and the
     * import they exist to cover would never run.
     */
    @Test
    void shouldFreezeTimeAfterTheNewestFixtureRow() {
        Instant newestPekaoRow = Instant.parse("2026-01-09T00:00:00Z");

        assertThat(clock.instant())
                .as("the test clock must be after the newest fixture row, or every row is 'in the future'")
                .isAfter(newestPekaoRow)
                .isEqualTo(FixedClockConfig.FIXED_NOW.toInstant());
    }

    /** Both canonical fixtures are readable from where K12 generates them. */
    @Test
    void shouldReadBothCanonicalFixturesFromTheirOneHome() {
        assertThat(goldenCanonicalCsv()).isNotEmpty();
        assertThat(cardHeavyCanonicalCsv()).isNotEmpty();

        String header = new String(goldenCanonicalCsv()).lines().findFirst().orElseThrow();
        assertThat(header.split(",")).as("the canonical format is 17 columns").hasSize(17);
    }

    /** Registration works without the user module, and the JWT is what identifies the caller. */
    @Test
    void shouldRegisterAUserAndAnswerAsThem() {
        registerAndAuthenticate();

        assertThat(accessToken).isNotBlank();
        assertThat(userId).startsWith("U");
    }

    /**
     * One real request, all the way to a session in Mongo.
     *
     * <p>This is the assertion that proves the base: a cash flow created over HTTP, a multipart upload
     * accepted with 202, a session readable through the same API a browser would use, and a row in the
     * database to back it. Everything after it is somebody else's task.
     */
    @Test
    void shouldStartAnIngestionAndRecordTheSession() {
        registerAndAuthenticate();

        ResponseEntity<String> created = cashFlow.createWithHistory(userId, "Ingestion base",
                "2023-01", Money.of(new BigDecimal("863.94"), "PLN"), FIXTURE_IBAN);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        String cashFlowId = created.getBody().replace("\"", "");
        assertThat(cashFlowId).startsWith("CF");

        ResponseEntity<IngestionDto.StartedIngestionJson> started =
                ingestion.start(cashFlowId, goldenCanonicalCsv(), "nestbank-canonical.csv", "AUTOPILOT");

        assertThat(started.getStatusCode())
                .as("202 - the work has not happened yet, the owner may close the tab")
                .isEqualTo(HttpStatus.ACCEPTED);
        assertThat(started.getBody().phase()).isEqualTo(IngestionPhase.PARSED);

        String sessionId = started.getBody().sessionId();
        assertThat(sessionRepository.findById(SessionId.of(sessionId)))
                .as("the session is written before the first instruction goes out, so a crash is resumable")
                .isPresent();

        ResponseEntity<IngestionDto.IngestionSessionJson> read = ingestion.session(sessionId);
        assertThat(read.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(read.getBody().sessionId()).isEqualTo(sessionId);
        assertThat(read.getBody().cashFlowId()).isEqualTo(cashFlowId);
        assertThat(read.getBody().counters().parsed())
                .as("the whole statement parsed in process before any step was dispatched")
                .isEqualTo(402);

        List<IngestionDto.IngestionSessionSummaryJson> sessions =
                ingestion.sessionsOf(cashFlowId).getBody();
        assertThat(sessions).extracting(IngestionDto.IngestionSessionSummaryJson::sessionId)
                .containsExactly(sessionId);
    }

    /** Somebody else's session is absent, not forbidden - 403 would confirm it exists. */
    @Test
    void shouldAnswer404ForSomebodyElsesSession() {
        registerAndAuthenticate();
        ResponseEntity<String> created = cashFlow.createWithHistory(userId, "Not yours",
                "2023-01", Money.of(new BigDecimal("863.94"), "PLN"), FIXTURE_IBAN);
        String cashFlowId = created.getBody().replace("\"", "");
        String sessionId = ingestion.start(cashFlowId, goldenCanonicalCsv(),
                "nestbank-canonical.csv", "AUTOPILOT").getBody().sessionId();

        registerAndAuthenticate();

        ResponseEntity<String> answer = ingestion.sessionAsText(sessionId);

        assertThat(answer.getStatusCode())
                .as("404, not 403 - confirming it exists is itself an answer nobody asking about "
                        + "somebody else's statement is entitled to")
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(answer.getBody()).contains("INGESTION_SESSION_NOT_FOUND");
    }

    /** The classifier is a stub, and nothing has asked it anything. */
    @Test
    void shouldWireTheStubbedClassifierAndNotCallIt() {
        assertThat(classifier).isNotNull();
        assertThat(classifier.timesAsked())
                .as("the model is only asked when the free ladder cannot settle a group")
                .isZero();
    }
}
