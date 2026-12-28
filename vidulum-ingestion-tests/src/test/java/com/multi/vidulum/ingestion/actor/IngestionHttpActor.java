package com.multi.vidulum.ingestion.actor;

import com.multi.vidulum.ingestion.Endpoints;
import com.multi.vidulum.common.error.ApiError;
import com.multi.vidulum.ingestion_conductor.app.IngestionDto;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

import static org.awaitility.Awaitility.await;

/**
 * Everything a test says to {@code /api/v2/ingestion}, and nothing it says to anything else.
 *
 * <p>The actor pattern CLAUDE.md asks for, and the reason it earns its place here more than usual:
 * the whole claim of this redesign is <b>two state-changing requests instead of seven</b>, and
 * {@link #stateChangingRequests()} is what makes that claim testable rather than asserted in prose.
 * A test counts the actor's calls; a test that built its own requests could not.
 *
 * <p>Only the three endpoints that exist are here. {@code POST /decisions} (S9), {@code /balance}
 * (S18), {@code /compensate} (W2), {@code /abandon} (S15) and {@code GET /rows} (S11) are
 * deliberately absent rather than stubbed - a method answering 404 would read like a flaky test
 * instead of unwritten work.
 */
public class IngestionHttpActor {

    private final TestRestTemplate http;
    private final Supplier<HttpHeaders> authorised;
    private int stateChangingRequests;

    public IngestionHttpActor(TestRestTemplate http, Supplier<HttpHeaders> authorised) {
        this.http = http;
        this.authorised = authorised;
    }

    /**
     * Upload a canonical CSV and let the process begin. Answers 202 - the work has not happened yet.
     *
     * @param autonomyLevel {@code AUTOPILOT}, {@code REVIEW_MATERIAL}, {@code REVIEW_ALL}, or null for
     *                      the recommended policy
     */
    public ResponseEntity<IngestionDto.StartedIngestionJson> start(String cashFlowId, byte[] csv,
                                                                   String fileName,
                                                                   String autonomyLevel) {
        stateChangingRequests++;

        HttpHeaders headers = authorised.get();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        return http.postForEntity(Endpoints.Ingestion.start(cashFlowId, autonomyLevel),
                new HttpEntity<>(multipart(csv, fileName), headers),
                IngestionDto.StartedIngestionJson.class);
    }

    /**
     * The same request, for the refusals that never become a session.
     *
     * <p>Shares {@link #multipart} with {@link #start} on purpose: a test that hand-rolled its own
     * multipart body would be asserting against a request the application never receives, and the
     * part name and the {@code autonomyLevel} query parameter are exactly the details such a copy
     * gets wrong.
     */
    public ResponseEntity<ApiError> startExpectingError(String cashFlowId, byte[] csv,
                                                        String fileName, String autonomyLevel) {
        stateChangingRequests++;

        HttpHeaders headers = authorised.get();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        return http.exchange(Endpoints.Ingestion.start(cashFlowId, autonomyLevel),
                org.springframework.http.HttpMethod.POST,
                new HttpEntity<>(multipart(csv, fileName), headers),
                ApiError.class);
    }

    private static MultiValueMap<String, Object> multipart(byte[] csv, String fileName) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new ByteArrayResource(csv) {
            @Override
            public String getFilename() {
                return fileName;
            }
        });
        return body;
    }

    /** The whole state of one session - the single request every screen renders from. */
    public ResponseEntity<IngestionDto.IngestionSessionJson> session(String sessionId) {
        return http.exchange(Endpoints.Ingestion.session(sessionId), HttpMethod.GET,
                new HttpEntity<>(authorised.get()), IngestionDto.IngestionSessionJson.class);
    }

    /**
     * The same request, with the body left as text.
     *
     * <p>Needed because a <b>typed</b> call cannot read an error body: a 404 answers with
     * {@code ApiError}, and asking {@link org.springframework.web.client.RestTemplate} for an
     * {@code IngestionSessionJson} makes it try to map that into the record and fail on
     * {@code boolean terminal} being absent - which reads like a broken test instead of a 404.
     */
    public ResponseEntity<String> sessionAsText(String sessionId) {
        return http.exchange(Endpoints.Ingestion.session(sessionId), HttpMethod.GET,
                new HttpEntity<>(authorised.get()), String.class);
    }

    /** The sessions of one cash flow, newest first. Somebody else's cash flow answers empty. */
    public ResponseEntity<List<IngestionDto.IngestionSessionSummaryJson>> sessionsOf(String cashFlowId) {
        return http.exchange(Endpoints.Ingestion.ofCashFlow(cashFlowId), HttpMethod.GET,
                new HttpEntity<>(authorised.get()),
                new org.springframework.core.ParameterizedTypeReference<>() {
                });
    }

    /**
     * Wait for the process to reach a phase, or fail saying where it actually got to.
     *
     * <p>Awaitility rather than a sleep, because the steps travel over a broker and the time they take
     * is not a constant. The failure message carries the phase and the last step's status - a bare
     * timeout would send the reader to the logs for the one fact they need.
     */
    public IngestionDto.IngestionSessionJson awaitPhase(String sessionId, IngestionPhase phase,
                                                        Duration timeout) {
        await("session " + sessionId + " reaching " + phase)
                .atMost(timeout)
                .pollInterval(Duration.ofMillis(200))
                .until(() -> session(sessionId).getBody().phase() == phase);
        return session(sessionId).getBody();
    }

    /**
     * How many requests actually changed something.
     *
     * <p>{@code GET}s are not counted, and that is the measurement: the flow this replaces needs seven
     * state-changing calls in a fixed order, each with a differently shaped response, and the browser
     * has to know which of three routes to take.
     */
    public int stateChangingRequests() {
        return stateChangingRequests;
    }

    public void forgetRequestCount() {
        stateChangingRequests = 0;
    }
}
