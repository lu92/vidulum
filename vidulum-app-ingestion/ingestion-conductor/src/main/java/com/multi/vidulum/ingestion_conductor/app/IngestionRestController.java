package com.multi.vidulum.ingestion_conductor.app;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.common.auth.AuthenticatedUserProvider;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.app.commands.start_ingestion.StartIngestionCommand;
import com.multi.vidulum.ingestion_conductor.app.queries.GetIngestionSessionQuery;
import com.multi.vidulum.ingestion_conductor.app.queries.ListIngestionSessionsQuery;
import com.multi.vidulum.ingestion_conductor.domain.AutonomyPolicy;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.shared.cqrs.CommandGateway;
import com.multi.vidulum.shared.cqrs.QueryGateway;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/**
 * The three ways in and out of an ingestion.
 *
 * <pre>
 * POST /api/v2/ingestion                     202 + sessionId
 * GET  /api/v2/ingestion/{sessionId}         the whole state of the process
 * GET  /api/v2/ingestion?cashFlowId=         the sessions of one cash flow
 * </pre>
 *
 * <p><b>Two requests instead of seven, and one of them is a GET.</b> The module this replaces needs
 * seven calls in a fixed order, each answering a different shape, and the browser has to know which of
 * three routes to take; here the process knows its own order and the screen renders {@code phase}.
 *
 * <p><b>202, not 200.</b> The work has not happened when this returns - the import runs outside the
 * request, so the owner can close the tab and come back to the session from the list. The module being
 * replaced runs its import inside the request thread.
 *
 * <p><b>The user id comes from the JWT and never from the request</b>, the same as
 * {@code /exchange-connection}, so nobody can start an import on somebody else's cash flow. A session
 * belonging to another user answers <b>404 rather than 403</b>: a 403 would confirm it exists.
 *
 * <p>Under {@code /api/v2}, which cost nothing to adopt - measured rather than assumed in the boundary
 * audit: no collision anywhere in the repository, {@code anyRequest().authenticated()} protects it with
 * no change to {@code SecurityConfiguration}, CORS is registered on {@code /**}, and
 * {@code ErrorHttpHandler} is a global advice, so every {@code BusinessException} raised here maps
 * itself.
 *
 * <p>A session is a resource, so it is {@code /{sessionId}} rather than nested under the cash flow: the
 * id is globally unique, and five levels of path is what makes the v1 addresses hard to remember. The
 * {@code cf=} convention stays in v1.
 */
@Slf4j
@AllArgsConstructor
@RestController
@RequestMapping("/api/v2/ingestion")
public class IngestionRestController {

    private final CommandGateway commandGateway;
    private final QueryGateway queryGateway;
    private final AuthenticatedUserProvider authenticatedUserProvider;

    /**
     * Start an ingestion from a canonical CSV.
     *
     * <p>The file comes as bytes and the conductor parses it in process - it does <b>not</b> call
     * {@code bank-data-adapter} to fetch it. This application already created categories by calling its
     * own REST endpoints over loopback inside one JVM, and that is a named trap; the UI has the file
     * either from the transformation it just ran or from the adapter's public download.
     *
     * <p>Refusals arrive before anything is written: an unknown cash flow is 404, a closed one 400, a
     * second concurrent session 409 - and the 409 names the running session, because the screen links
     * to it rather than reporting an error.
     *
     * @param transformationId correlation only, so an audit can tie the session to the AI
     *                         transformation it came from. Nothing is ever fetched with it.
     */
    @PostMapping(consumes = "multipart/form-data")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public IngestionDto.StartedIngestionJson start(
            @RequestPart("file") MultipartFile file,
            @RequestParam("cashFlowId") String cashFlowId,
            @RequestParam(value = "transformationId", required = false) String transformationId,
            @RequestParam(value = "autonomyLevel", required = false) String autonomyLevel) {

        UserId owner = currentUser();
        log.debug("starting an ingestion of {} into {} for {}",
                file.getOriginalFilename(), cashFlowId, owner.getId());

        SessionId sessionId = commandGateway.send(new StartIngestionCommand(
                CashFlowId.of(cashFlowId), owner, bytesOf(file), file.getOriginalFilename(),
                transformationId, policyFrom(autonomyLevel)));

        return new IngestionDto.StartedIngestionJson(sessionId.value(),
                session(sessionId, owner).getPhase());
    }

    /**
     * The whole state of one session - phases, steps, timings, counters, groups, decisions, failure.
     *
     * <p><b>One request renders every screen</b>, which is the point: the UI holds no process state of
     * its own, so it cannot disagree with the server about where the import got to. The module being
     * replaced needs this from two entities, and at the moment of failure the first one loses the link
     * to the second.
     */
    @GetMapping("/{sessionId}")
    public IngestionDto.IngestionSessionJson get(@PathVariable String sessionId) {
        return IngestionDto.IngestionSessionJson.from(
                session(SessionId.of(sessionId), currentUser()));
    }

    /**
     * The sessions of one cash flow, newest first.
     *
     * <p>Filtered by a query parameter, like the existing {@code GET /cash-flow?userId=}, rather than
     * nested under the cash flow - a session is its own resource.
     */
    @GetMapping
    public List<IngestionDto.IngestionSessionSummaryJson> list(
            @RequestParam("cashFlowId") String cashFlowId) {

        List<IngestionSessionEntity> sessions = queryGateway.send(
                new ListIngestionSessionsQuery(CashFlowId.of(cashFlowId), currentUser()));

        return sessions.stream().map(IngestionDto.IngestionSessionSummaryJson::from).toList();
    }

    private IngestionSessionEntity session(SessionId sessionId, UserId owner) {
        return queryGateway.send(new GetIngestionSessionQuery(sessionId, owner));
    }

    /**
     * {@code null} means the recommended policy, which is REVIEW_MATERIAL until the cash flow contract
     * gains {@code recategorize} (task X1) - AUTOPILOT is only honest when a category can be corrected
     * after the import.
     */
    private static AutonomyPolicy policyFrom(String autonomyLevel) {
        if (autonomyLevel == null || autonomyLevel.isBlank()) {
            return null;
        }
        return AutonomyPolicy.AutonomyLevel.valueOf(autonomyLevel.toUpperCase())
                == AutonomyPolicy.AutonomyLevel.AUTOPILOT
                ? AutonomyPolicy.autopilot()
                : AutonomyPolicy.recommended();
    }

    private static byte[] bytesOf(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException unreadable) {
            throw new com.multi.vidulum.ingestion_intake.InvalidCanonicalCsvException(
                    "the uploaded file could not be read", unreadable);
        }
    }

    private UserId currentUser() {
        return authenticatedUserProvider.getCurrentUserId();
    }
}
