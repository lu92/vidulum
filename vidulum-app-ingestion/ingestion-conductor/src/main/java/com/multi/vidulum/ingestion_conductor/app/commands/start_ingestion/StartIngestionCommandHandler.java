package com.multi.vidulum.ingestion_conductor.app.commands.start_ingestion;

import com.multi.vidulum.cashflow.api.CashFlowSkeletonModuleApi;
import com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_conductor.domain.AutonomyPolicy;
import com.multi.vidulum.ingestion_conductor.domain.Fingerprint;
import com.multi.vidulum.ingestion_conductor.domain.DomainIngestionSessionRepository;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.ingestion_conductor.domain.RowCounters;
import com.multi.vidulum.ingestion_conductor.saga.IngestionSaga;
import com.multi.vidulum.ingestion_conductor.saga.NextAction;
import com.multi.vidulum.ingestion_conductor.saga.StepDispatcher;
import com.multi.vidulum.ingestion_intake.CanonicalCsvParser;
import com.multi.vidulum.ingestion_intake.ParseResult;
import com.multi.vidulum.shared.cqrs.commands.CommandHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Turns an upload into a session, or refuses it before anything is written.
 *
 * <p>Four things happen here, in this order, and the order is the contract:
 *
 * <ol>
 *   <li><b>Pre-flight against the cash flow.</b> {@code exists} and {@code skeletonOf} - the only two
 *       methods this module calls on that contract - so an unknown or closed cash flow is answered
 *       immediately and <b>no session is created</b>. A 404 that leaves a half-born session behind is
 *       worse than a 404.
 *   <li><b>Idempotency by content.</b> The same bytes for the same cash flow return the session that
 *       already exists rather than starting a second import. Checked <i>before</i> the active-session
 *       guard, because re-uploading the same file while its session runs is a double-click, not a
 *       conflict.
 *   <li><b>One running session per cash flow in SETUP.</b> See {@link IngestionAlreadyActiveException}
 *       for why this guard exists at all.
 *   <li><b>Parsing in process.</b> {@code ingestion-intake} is a leaf with no Spring and no storage,
 *       so there is no broker round trip for a pure function. A file that is not a canonical CSV
 *       throws; a bad <i>row</i> does not - it becomes a counter and the import carries on.
 * </ol>
 *
 * <p>Then the session is saved in {@link IngestionPhase#PARSED} and the saga is asked what to do,
 * which is always the same thing at this point - dispatch VALIDATE - but it is asked rather than
 * assumed, so there is exactly one place that decides the order of steps.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StartIngestionCommandHandler implements CommandHandler<StartIngestionCommand, SessionId> {

    private final CashFlowSkeletonModuleApi cashFlowSkeletonApi;
    private final OwnedAccountsProvider ownedAccounts;
    private final CanonicalCsvParser parser;
    private final DomainIngestionSessionRepository repository;
    private final IngestionSaga saga;
    private final StepDispatcher dispatcher;
    private final SessionIdGenerator sessionIds;
    private final Clock clock;

    @Override
    public SessionId handle(StartIngestionCommand command) {
        Instant now = clock.instant();

        // One call answers both questions: the contract documents that skeletonOf throws
        // CashFlowNotFoundException when there is no such cash flow, and both of its transports do.
        // Asking exists() first would be a second call - over HTTP, a second request - for data this
        // one already brings back.
        CashFlowSkeletonView skeleton = cashFlowSkeletonApi.skeletonOf(command.cashFlowId());
        if (skeleton.isClosed()) {
            throw new CashFlowClosedForImportException(command.cashFlowId());
        }

        Fingerprint canonicalCsvFingerprint = Fingerprint.of(command.csv());

        Optional<IngestionSessionEntity> sameFile =
                repository.findBySha256(command.cashFlowId(), canonicalCsvFingerprint);
        if (sameFile.isPresent()) {
            IngestionSessionEntity existing = sameFile.get();
            log.debug("file {} was already uploaded for {} - returning session {}",
                    canonicalCsvFingerprint.shortened(), command.cashFlowId().id(), existing.getSessionId());
            return existing.id();
        }

        // Only while the cash flow is in SETUP: once it is OPEN, each upload adds to a history that
        // nobody is going to roll back wholesale, so overlapping sessions stop being dangerous.
        if (skeleton.isInSetup()) {
            repository.activeSessionIdFor(command.cashFlowId()).ifPresent(active -> {
                throw new IngestionAlreadyActiveException(command.cashFlowId(), active.value());
            });
        }

        ParseResult parsed = parser.parse(command.csv(), StandardCharsets.UTF_8);
        // Asked here and nowhere later: UserFinancialProfileApi answers for whoever holds the JWT, and
        // this is the only point in an ingestion where somebody does. The answer travels in the
        // instruction, so no worker has to ask a caller-scoped contract from a background thread.
        OwnedAccounts owned = ownedAccounts.of(command.owner());
        IngestionSessionEntity session = newSession(command, canonicalCsvFingerprint, parsed, now);
        repository.save(session);

        dispatchFirstStep(session, parsed.rows(), owned, now);
        return session.id();
    }

    private IngestionSessionEntity newSession(StartIngestionCommand command,
                                              Fingerprint canonicalCsvFingerprint,
                                              ParseResult parsed, Instant now) {
        return IngestionSessionEntity.builder()
                .sessionId(sessionIds.next().value())
                .cashFlowId(command.cashFlowId().id())
                .ownerId(command.owner().getId())
                .transformationId(command.transformationId())
                .originalFileName(command.fileName())
                .canonicalCsvSha256(canonicalCsvFingerprint.value())
                .phase(IngestionPhase.PARSED)
                .policy(command.policy() == null ? AutonomyPolicy.recommended() : command.policy())
                .createdAt(now)
                .lastModifiedAt(now)
                // Rows that would not parse are already known; everything else is still a question for
                // VALIDATE, which is why only these two counters are filled.
                .counters(new RowCounters(parsed.totalRows(), parsed.successfulRows(), 0, 0,
                        parsed.failedRows(), 0, 0, 0, 0))
                .build();
    }

    /**
     * Records the step and sends it - in that order.
     *
     * <p>The record goes in first so that a crash between the two leaves a step with no reply, which
     * the recovery scheduler can resume (task W3). The other order would lose the instruction entirely.
     */
    private void dispatchFirstStep(IngestionSessionEntity session, List<CanonicalRow> rows,
                                   OwnedAccounts ownedAccounts, Instant now) {
        NextAction action = saga.start(session, rows, ownedAccounts, now);
        if (!(action instanceof NextAction.Dispatch dispatch)) {
            log.warn("the saga declined to start session {}: {}", session.getSessionId(), action);
            return;
        }
        SagaInstruction instruction = dispatch.instruction();
        session.beginStep(
                IngestionSaga.stepId(session, instruction.step(), 1, 1),
                instruction.step(), 1, instruction.instructionId(), now, saga.deadlineFor(now));
        repository.save(session);
        dispatcher.dispatch(instruction);
    }
}
