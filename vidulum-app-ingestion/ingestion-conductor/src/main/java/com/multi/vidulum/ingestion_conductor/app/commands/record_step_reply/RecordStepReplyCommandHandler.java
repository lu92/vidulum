package com.multi.vidulum.ingestion_conductor.app.commands.record_step_reply;

import com.multi.vidulum.ingestion_conductor.api.BalanceConfirmed;
import com.multi.vidulum.ingestion_conductor.api.CategoriesProvisioned;
import com.multi.vidulum.ingestion_conductor.api.CategoriesResolved;
import com.multi.vidulum.ingestion_conductor.api.DecisionsLearned;
import com.multi.vidulum.ingestion_conductor.api.GroupsClassified;
import com.multi.vidulum.ingestion_conductor.api.ImportCompensated;
import com.multi.vidulum.ingestion_conductor.api.ImportMarked;
import com.multi.vidulum.ingestion_conductor.api.ImportProgress;
import com.multi.vidulum.ingestion_conductor.api.LearnedForgotten;
import com.multi.vidulum.ingestion_conductor.api.ResolutionApplied;
import com.multi.vidulum.ingestion_conductor.api.RowsDiscarded;
import com.multi.vidulum.ingestion_conductor.api.RowsImported;
import com.multi.vidulum.ingestion_conductor.api.RowsValidated;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.StepOutcome;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.StepStatus;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;
import com.multi.vidulum.ingestion_conductor.domain.BalanceCheck;
import com.multi.vidulum.ingestion_conductor.domain.DecisionKind;
import com.multi.vidulum.ingestion_conductor.domain.DecisionRecord;
import com.multi.vidulum.ingestion_conductor.domain.DomainIngestionSessionRepository;
import com.multi.vidulum.ingestion_conductor.domain.GroupRecord;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.ingestion_conductor.domain.RowCounters;
import com.multi.vidulum.ingestion_conductor.saga.IngestionSaga;
import com.multi.vidulum.ingestion_conductor.saga.SagaInstructions;
import com.multi.vidulum.ingestion_conductor.saga.NextAction;
import com.multi.vidulum.ingestion_conductor.saga.StepDispatcher;
import com.multi.vidulum.shared.cqrs.commands.CommandHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Books a worker's answer on the session, then does what the saga says.
 *
 * <p>The split matters and is the whole reason the saga is a pure function: <b>this class writes and
 * sends, the saga decides, and neither does the other's job.</b> Reading one of them tells you what
 * happens; reading the other tells you why.
 *
 * <p>Three replies must be harmless rather than exceptional, because a broker redelivers and a
 * recovery can race a late answer:
 *
 * <ul>
 *   <li><b>A reply for a session that no longer exists</b> - retention removed it, or it was never
 *       there. Logged and dropped: a listener that throws here stops consuming for everybody.
 *   <li><b>A duplicate</b> - the same instruction id, whose step is already closed.
 *   <li><b>A reply for a superseded attempt</b> - the instruction id is the same by design, so only the
 *       step id can tell attempt two's answer from attempt three's.
 * </ul>
 *
 * <p>The saga recognises all three and answers {@link NextAction.Ignore}, so the rule lives in one
 * place; this class only has to not write anything when it hears that.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecordStepReplyCommandHandler implements CommandHandler<RecordStepReplyCommand, Void> {

    private final DomainIngestionSessionRepository repository;
    private final IngestionSaga saga;
    private final StepDispatcher dispatcher;
    private final Clock clock;

    @Override
    public Void handle(RecordStepReplyCommand command) {
        StepReply reply = command.reply();
        Instant now = clock.instant();

        Optional<IngestionSessionEntity> found =
                repository.findById(SessionId.of(reply.sessionId()));
        if (found.isEmpty()) {
            log.warn("reply for {} on step {} has no session - dropping it",
                    reply.sessionId(), reply.step());
            return null;
        }
        IngestionSessionEntity session = found.get();

        NextAction action = saga.next(session, reply, now);
        if (action instanceof NextAction.Ignore ignore) {
            // Progress on the running step is the one Ignore that still has something to write down.
            if (reply.status() == StepStatus.PARTIAL
                    && session.isCurrentReply(reply.stepId(), reply.instructionId())) {
                absorb(session, reply.outcome(), now);
                repository.save(session);
                return null;
            }
            log.debug("ignoring reply {} for session {}: {}",
                    reply.stepId(), reply.sessionId(), ignore.reason());
            return null;
        }

        session.finishStep(reply.stepId(), reply.status(), reply.stepId(), reply.failure(), now);
        absorb(session, reply.outcome(), now);
        apply(session, action, now);
        return null;
    }

    /**
     * The instruction, built again now that the reply has been written down.
     *
     * <p><b>Found by Z4, and it was silent.</b> {@code saga.next} runs <i>before</i>
     * {@link #absorb}, because deciding whether a reply even concerns the running step has to happen
     * before anything is written. But the saga builds the next instruction while deciding - and an
     * instruction built from the session reads the session. So {@code APPLY_RESOLUTION} was built from
     * {@code settledGroups()} <b>before</b> the resolutions in the RESOLVE reply had been written onto
     * those groups, and went out with an empty map: 402 rows resolved to nothing, and the import
     * carried on and succeeded with every row uncategorised.
     *
     * <p>Rebuilding here rather than reordering {@code handle}, because the order there is correct and
     * load-bearing: ignore first, write second, send last. What was wrong is only <i>when</i> the
     * payload is composed, and {@link SagaInstructions#rebuildableFromTheSession} already names exactly
     * the steps whose payload comes from the session - VALIDATE and LEARN carry data the session never
     * holds, so for those the instruction the saga built is the only one there is.
     */
    private static SagaInstruction rebuiltFromTheWrittenSession(IngestionSessionEntity session,
                                                                SagaInstruction instruction) {
        if (!SagaInstructions.rebuildableFromTheSession(instruction.step())) {
            return instruction;
        }
        return SagaInstructions.forStep(session, instruction.step(), instruction.attempt());
    }

    /** Turns the decision into writes and at most one send. */
    private void apply(IngestionSessionEntity session, NextAction action, Instant now) {
        switch (action) {
            case NextAction.Dispatch dispatch -> send(session, rebuiltFromTheWrittenSession(
                    session, dispatch.instruction()), now);

            case NextAction.Ask ask -> {
                session.recordDecisions(asDecisionRecords(ask, now), now);
                settleQuietly(session, ask, now);
                session.moveTo(IngestionPhase.AWAITING_DECISION, now);
                repository.save(session);
            }

            case NextAction.Finish finish -> {
                session.moveTo(finish.terminalPhase(), now);
                repository.save(session);
            }

            // The chain is sent one at a time: each next step goes out when the previous one replies,
            // because undoing the import before forgetting what it taught would leave a pattern
            // learned from an import that no longer exists.
            case NextAction.Compensate compensate -> {
                session.fail(compensate.cause(), now);
                repository.save(session);
                compensate.first().ifPresentOrElse(
                        first -> send(session, first, now),
                        () -> log.debug("nothing to compensate for session {}", session.getSessionId()));
            }

            case NextAction.Fail fail -> {
                session.fail(fail.failure(), now);
                repository.save(session);
            }

            case NextAction.Ignore ignore -> log.debug("nothing to do: {}", ignore.reason());
        }
    }

    /**
     * Records the step, saves, then sends - in that order.
     *
     * <p>A crash between the write and the send leaves a step with no reply, which the recovery
     * scheduler resumes with the same instruction id (task W3). The other order loses the instruction
     * with nothing to show that it ever existed.
     */
    private void send(IngestionSessionEntity session, SagaInstruction instruction, Instant now) {
        // A compensating step moves no phase: the session keeps whatever it had reached - FAILED, or
        // the import it is undoing - and only becomes COMPENSATED when the chain finishes. Moving it
        // here is what the terminal-phase guard on the entity caught, and the guard was right: a
        // session that is being undone must not start claiming it is importing again.
        phaseFor(instruction.step()).ifPresent(phase -> session.moveTo(phase, now));
        session.beginStep(
                IngestionSaga.stepId(session, instruction.step(),
                        occurrenceIn(instruction.instructionId()), instruction.attempt()),
                instruction.step(), instruction.attempt(), instruction.instructionId(), now,
                saga.deadlineFor(now));
        repository.save(session);
        dispatcher.dispatch(instruction);
    }

    /**
     * Which phase a session is in while a step runs.
     *
     * <p>Named after what is <i>happening</i>, not after what has finished: an owner watching the
     * screen wants to read "importing", and the phase is the only thing the screen renders from.
     */
    private static Optional<IngestionPhase> phaseFor(
            com.multi.vidulum.ingestion_conductor.api.IngestionStep step) {
        return switch (step) {
            case PARSE, VALIDATE -> Optional.of(IngestionPhase.PARSED);
            case RESOLVE, CLASSIFY, LEARN, APPLY_RESOLUTION -> Optional.of(IngestionPhase.VALIDATED);
            case PROVISION_CATEGORIES -> Optional.of(IngestionPhase.PROVISIONING_CATEGORIES);
            case IMPORT, MARK_IMPORTED, CONFIRM_BALANCE -> Optional.of(IngestionPhase.IMPORTING);
            // No phase of their own - see the note in send().
            case UNIMPORT, UNLEARN, DISCARD_ROWS -> Optional.empty();
        };
    }

    /** The occurrence encoded in a derived instruction id - see {@link IngestionSaga}. */
    private static int occurrenceIn(String instructionId) {
        int lastColon = instructionId.lastIndexOf(':');
        if (lastColon < 0) {
            return 1;
        }
        try {
            return Integer.parseInt(instructionId.substring(lastColon + 1));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /**
     * Writes down what the step produced.
     *
     * <p>An exhaustive switch over the sealed outcome, so a fourteenth cannot be added without the
     * compiler asking where its numbers go. The ones that produce nothing the session needs to
     * remember say so explicitly rather than falling through a default.
     */
    private static void absorb(IngestionSessionEntity session, StepOutcome outcome, Instant now) {
        if (outcome == null) {
            return;
        }
        switch (outcome) {
            case RowsValidated validated -> {
                RowCounters before = session.getCounters();
                session.recordCounters(new RowCounters(validated.total(), before.parsed(),
                        validated.valid(), validated.duplicate(), validated.rejected(),
                        before.resolved(), validated.valid(), before.imported(),
                        before.failedToImport()), now);
                session.recordGroups(asGroupRecords(validated.groups()), now);
            }

            case CategoriesResolved resolved -> {
                // The plan is as much a decision as the resolutions are, and PROVISION_CATEGORIES is
                // two steps away - the session is what carries it there.
                session.recordCategoryPlan(resolved.plan(), now);
                resolved.resolved().forEach((key, resolution) ->
                        session.getGroups().stream()
                                .filter(group -> group.groupKey().equals(key.value()))
                                .findFirst()
                                .ifPresent(group ->
                                        session.replaceGroup(group.resolvedWith(resolution), now)));
                RowCounters counters = session.getCounters();
                int settled = (int) session.getGroups().stream().filter(GroupRecord::isResolved).count();
                session.recordCounters(new RowCounters(counters.total(), counters.parsed(),
                        counters.valid(), counters.duplicate(), counters.rejected(), settled,
                        Math.max(0, session.getGroups().size() - settled), counters.imported(),
                        counters.failedToImport()), now);
            }

            case ResolutionApplied applied -> {
                RowCounters counters = session.getCounters();
                session.recordCounters(new RowCounters(counters.total(), counters.parsed(),
                        counters.valid(), counters.duplicate(), counters.rejected(),
                        applied.rowsResolved(), applied.rowsStillUnresolved(), counters.imported(),
                        counters.failedToImport()), now);
            }

            case CategoriesProvisioned provisioned -> session.recordCompensations(
                    session.getCompensations().withCreatedCategories(
                            provisioned.created().stream().map(category -> category.name().name())
                                    .toList()), now);

            case DecisionsLearned learned -> session.recordCompensations(
                    session.getCompensations().withLearned(learned.patternIds(),
                            learned.mappingIds()), now);

            case ImportProgress progress -> {
                RowCounters counters = session.getCounters();
                session.recordCounters(new RowCounters(counters.total(), counters.parsed(),
                        counters.valid(), counters.duplicate(), counters.rejected(),
                        counters.resolved(), counters.unresolved(), progress.imported(),
                        progress.failed()), now);
            }

            case RowsImported imported -> {
                RowCounters counters = session.getCounters();
                session.recordCounters(new RowCounters(counters.total(), counters.parsed(),
                        counters.valid(), counters.duplicate(), counters.rejected(),
                        counters.resolved(), counters.unresolved(), imported.pairs().size(),
                        imported.failed().size()), now);
                session.recordCompensations(session.getCompensations().withImported(
                        imported.pairs().stream().map(ImportedPair::cashChangeId)
                                .map(com.multi.vidulum.common.CashChangeId::id).toList(),
                        IngestionSaga.rollbackDeadline(now)), now);
            }

            case BalanceConfirmed confirmed -> session.recordBalanceCheck(new BalanceCheck(
                    confirmed.source(), confirmed.asOf(), confirmed.declaredBalance(),
                    confirmed.calculatedBalance(), confirmed.difference(),
                    confirmed.adjustmentId() == null ? null : confirmed.adjustmentId().id(),
                    now), now);

            // Nothing the session has to remember: the counts are already in the reply the owner can
            // read, and the row store knows the rest.
            case GroupsClassified ignored -> { }
            case ImportMarked ignored -> { }
            case ImportCompensated ignored -> { }
            case LearnedForgotten ignored -> { }
            case RowsDiscarded ignored -> { }
        }
    }

    private static List<GroupRecord> asGroupRecords(List<GroupSummary> groups) {
        List<GroupRecord> records = new ArrayList<>();
        for (GroupSummary group : groups) {
            records.add(new GroupRecord(group.key().value(), group.type(), group.rowCount(),
                    group.total(), group.samples(), group.valueShare(), group.merchant(),
                    group.bankCategory(), group.classificationWord(), group.selfTransfer(),
                    null, null, null));
        }
        return records;
    }

    private static List<DecisionRecord> asDecisionRecords(NextAction.Ask ask, Instant now) {
        List<DecisionRecord> records = new ArrayList<>();
        ask.requests().forEach(request -> records.add(new DecisionRecord(
                request.decisionId(), DecisionKind.CATEGORY, request.groupKey(), request.options(),
                request.recommended(), now, request.autoResolveAt(), null, null, null, null,
                request.valueCovered())));
        return records;
    }

    /**
     * Writes down the groups nobody was asked about, each with its reason.
     *
     * <p>Recorded rather than left implicit, because "we asked about five of eight and here is why not
     * the other three" is a fact about this import that nothing else keeps - and the owner's
     * review-later list is built from it.
     */
    private static void settleQuietly(IngestionSessionEntity session, NextAction.Ask ask, Instant now) {
        ask.autoResolved().forEach(settled -> session.getGroups().stream()
                .filter(group -> group.groupKey().equals(settled.groupKey()))
                .findFirst()
                .ifPresent(group -> session.replaceGroup(group.resolvedWith(
                        new com.multi.vidulum.ingestion_conductor.api.value.Resolution(
                                settled.applied().category(), settled.applied().parent(),
                                settled.applied().type(), settled.applied().source(),
                                settled.applied().confidence(), true,
                                settled.reason().name())), now)));
    }
}
