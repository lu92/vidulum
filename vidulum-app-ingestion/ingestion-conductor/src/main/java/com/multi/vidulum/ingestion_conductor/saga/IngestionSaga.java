package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepCommand;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.CategoriesResolved;
import com.multi.vidulum.ingestion_conductor.api.GroupsClassified;
import com.multi.vidulum.ingestion_conductor.api.RowsImported;
import com.multi.vidulum.ingestion_conductor.api.command.ApplyResolutionCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ClassifyGroupsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.CompensateImportCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ConfirmBalanceCommand;
import com.multi.vidulum.ingestion_conductor.api.command.DiscardRowsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ForgetLearnedCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ImportRowsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.MarkImportedCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ProvisionCategoriesCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ResolveCategoriesCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ValidateRowsCommand;
import com.multi.vidulum.ingestion_conductor.api.value.BalanceSource;
import com.multi.vidulum.ingestion_conductor.api.value.CategorySnapshot;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.domain.GroupRecord;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.ingestion_conductor.domain.StepRecord;
import com.multi.vidulum.ingestion_conductor.policy.MaterialityFilter;
import com.multi.vidulum.ingestion_conductor.saga.NextAction.Ask;
import com.multi.vidulum.ingestion_conductor.saga.NextAction.Compensate;
import com.multi.vidulum.ingestion_conductor.saga.NextAction.Dispatch;
import com.multi.vidulum.ingestion_conductor.saga.NextAction.Fail;
import com.multi.vidulum.ingestion_conductor.saga.NextAction.Finish;
import com.multi.vidulum.ingestion_conductor.saga.NextAction.Ignore;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The whole decision-making of the process, as a function.
 *
 * <p><b>No repository, no Kafka, no clock in a field</b> - which is why it can be tested by a
 * transition table instead of a scenario with Docker, and why the same table can be read as
 * documentation (task S13).
 *
 * <p>It decides; it does not act. Nothing here saves a session, sends a message, or reads a row: the
 * caller applies the returned {@link NextAction} and writes down what happened. That split is what
 * makes "what would the saga do if…" answerable without a running system.
 *
 * <h2>Where the ids come from, and why it matters</h2>
 *
 * <p>Both ids are <b>derived</b> rather than generated, so the function stays pure and - more
 * importantly - so that retrying is correct by construction:
 *
 * <pre>
 * commandId = {sessionId}:{step}:{occurrence}          same across every attempt
 * stepId    = {sessionId}:{step}:{occurrence}#{attempt} new for each attempt
 * </pre>
 *
 * A retry therefore reuses the command id, which is what lets a worker recognise a repeat and the
 * conductor ignore a duplicate reply, while each attempt still gets its own record. The occurrence
 * separates RESOLVE's two passes, which are different commands rather than a retry of one.
 */
public final class IngestionSaga {

    /** Until task K13 externalises it. */
    public static final int DEFAULT_MAX_ATTEMPTS = 3;
    /** How long a step may go unanswered before the recovery scheduler treats it as lost (W3). */
    public static final Duration DEFAULT_STEP_TIMEOUT = Duration.ofMinutes(5);
    private static final int DEFAULT_BATCH_SIZE = 100;
    private static final int DEFAULT_PROGRESS_EVERY = 50;
    /** How long after an import it may still be taken back (W2). */
    private static final Duration ROLLBACK_WINDOW = Duration.ofHours(1);

    private final int maxAttempts;
    private final Duration stepTimeout;
    private final MaterialityFilter materialityFilter;

    public IngestionSaga() {
        this(DEFAULT_MAX_ATTEMPTS, DEFAULT_STEP_TIMEOUT, new MaterialityFilter());
    }

    public IngestionSaga(int maxAttempts, Duration stepTimeout, MaterialityFilter materialityFilter) {
        this.maxAttempts = maxAttempts;
        this.stepTimeout = stepTimeout;
        this.materialityFilter = materialityFilter;
    }

    /**
     * The first step, once the bytes have become rows.
     *
     * <p><b>Takes the rows, unlike the two-argument signature in the design.</b> VALIDATE is the one
     * command that carries row data - everything after it travels by reference - so a {@code start}
     * that could not see the rows could not build the only command it exists to build. Parsing itself
     * happens in the caller: {@code ingestion-intake} is a leaf with no Spring, so the conductor calls
     * it in process rather than paying a broker round trip for a pure function.
     */
    public NextAction start(IngestionSessionEntity session, List<CanonicalRow> rows,
                           OwnedAccounts ownedAccounts, Instant now) {
        if (session == null) {
            return new Ignore("no session to start");
        }
        if (session.isTerminal()) {
            return new Ignore("session is already " + session.getPhase());
        }
        return dispatch(session, IngestionStep.VALIDATE, 1,
                    commandId ->
                new ValidateRowsCommand(session.getSessionId(), commandId, 1,
                        CashFlowId.of(session.getCashFlowId()), UserId.of(session.getOwnerId()),
                        null, null, ownedAccounts, 0, 1, rows));
    }

    /**
     * What to do about a worker's answer.
     *
     * @param session the session the reply claims to belong to, or {@code null} when there is no such
     *                session - answered with {@link Ignore} rather than an exception, because a broker
     *                redelivering a message for a session that has since been cleaned up is ordinary,
     *                not exceptional
     */
    public NextAction next(IngestionSessionEntity session, StepReply reply, Instant now) {
        if (session == null) {
            return new Ignore("unknown session " + (reply == null ? "?" : reply.sessionId()));
        }
        if (reply == null) {
            return new Ignore("no reply to act on");
        }
        Optional<StepRecord> current = session.currentStep();
        if (current.isEmpty()) {
            return new Ignore("no step is running; reply for " + reply.step() + " is late");
        }
        StepRecord running = current.get();
        if (!running.commandId().equals(reply.commandId())) {
            return new Ignore("reply carries commandId " + reply.commandId()
                    + " but " + running.commandId() + " is running - duplicate or stale");
        }
        if (!running.stepId().equals(reply.stepId())) {
            return new Ignore("reply is for attempt " + reply.stepId()
                    + " and " + running.stepId() + " is current");
        }

        return switch (reply.status()) {
            // Progress, not an ending: the step is still running and there is nothing to decide.
            case PARTIAL -> new Ignore("progress on " + reply.step() + ", still running");
            // Not allowed. Retrying cannot make it allowed, so there is nothing to retry.
            case REJECTED -> new Fail(reply.failure());
            case FAILED -> afterFailure(session, reply, running);
            case SUCCEEDED -> afterSuccess(session, reply, running, now);
        };
    }

    // ——————————————————————————————————————————————————————————— failure

    private NextAction afterFailure(IngestionSessionEntity session, StepReply reply,
                                    StepRecord running) {
        Failure failure = reply.failure();
        if (failure.retryable() && running.attempt() < maxAttempts) {
            return retry(session, running);
        }
        // The one step whose failure must not cost the import. The free ladder settled what it could;
        // the rest goes to the fallback, and the owner reviews it afterwards with the money already in.
        if (reply.step() == IngestionStep.CLASSIFY) {
            return dispatchResolve(session, 2, List.of());
        }
        return compensate(session, failure);
    }

    private NextAction retry(IngestionSessionEntity session, StepRecord running) {
        int attempt = running.attempt() + 1;
        return switch (running.step()) {
            case VALIDATE -> new Ignore("validate carries the rows; only the caller can rebuild it");
            case RESOLVE -> dispatch(session, IngestionStep.RESOLVE,
                    occurrenceOf(session, IngestionStep.RESOLVE),
                    commandId -> resolveCommand(session, commandId, attempt, passOf(session), List.of()));
            case CLASSIFY -> dispatch(session, IngestionStep.CLASSIFY, 1,
                    commandId -> classifyCommand(session, commandId, attempt));
            case APPLY_RESOLUTION -> dispatch(session, IngestionStep.APPLY_RESOLUTION, 1,
                    commandId -> applyResolutionCommand(session, commandId, attempt));
            case PROVISION_CATEGORIES -> dispatch(session, IngestionStep.PROVISION_CATEGORIES, 1,
                    commandId -> new ProvisionCategoriesCommand(session.getSessionId(), commandId,
                            attempt, CashFlowId.of(session.getCashFlowId()), null));
            case IMPORT -> dispatch(session, IngestionStep.IMPORT, 1,
                    commandId -> new ImportRowsCommand(session.getSessionId(), commandId, attempt,
                            CashFlowId.of(session.getCashFlowId()), DEFAULT_BATCH_SIZE,
                            DEFAULT_PROGRESS_EVERY));
            case MARK_IMPORTED -> dispatch(session, IngestionStep.MARK_IMPORTED, 1,
                    commandId -> new MarkImportedCommand(session.getSessionId(), commandId, attempt,
                            List.of()));
            case CONFIRM_BALANCE -> dispatch(session, IngestionStep.CONFIRM_BALANCE, 1,
                    commandId -> confirmBalanceCommand(session, commandId, attempt));
            case LEARN, PARSE, UNIMPORT, UNLEARN, DISCARD_ROWS ->
                    new Ignore("retrying " + running.step() + " is the caller's to rebuild");
        };
    }

    private static NextAction compensate(IngestionSessionEntity session, Failure cause) {
        List<StepCommand> chain = new ArrayList<>();
        var compensations = session.getCompensations();
        if (!compensations.importedCashChangeIds().isEmpty()
                || !compensations.createdCategoryNames().isEmpty()) {
            chain.add(new CompensateImportCommand(session.getSessionId(),
                    commandId(session, IngestionStep.UNIMPORT, 1), 1,
                    CashFlowId.of(session.getCashFlowId()),
                    compensations.importedCashChangeIds().stream()
                            .map(com.multi.vidulum.common.CashChangeId::of).toList(),
                    List.of()));
        }
        if (!compensations.learnedPatternIds().isEmpty()) {
            chain.add(new ForgetLearnedCommand(session.getSessionId(),
                    commandId(session, IngestionStep.UNLEARN, 1), 1,
                    CashFlowId.of(session.getCashFlowId()),
                    compensations.learnedPatternIds(), List.of()));
        }
        chain.add(new DiscardRowsCommand(session.getSessionId(),
                commandId(session, IngestionStep.DISCARD_ROWS, 1), 1));
        return new Compensate(chain, cause);
    }

    // ——————————————————————————————————————————————————————————— success

    private NextAction afterSuccess(IngestionSessionEntity session, StepReply reply,
                                    StepRecord running, Instant now) {
        return switch (reply.step()) {
            case PARSE -> dispatch(session, IngestionStep.VALIDATE, 1,
                    commandId -> new ValidateRowsCommand(session.getSessionId(), commandId, 1,
                            CashFlowId.of(session.getCashFlowId()), UserId.of(session.getOwnerId()),
                            null, null, OwnedAccounts.none(), 0, 1, List.of()));

            case VALIDATE -> dispatchResolve(session, 1, List.of());

            case RESOLVE -> afterResolve(session, reply, running, now);

            case CLASSIFY -> dispatchResolve(session, 2,
                    reply.outcome() instanceof GroupsClassified classified
                            ? classified.suggestions() : List.of());

            // Remembering comes before applying, because the second statement from the same bank
            // asking nothing is the largest saving after grouping.
            case LEARN -> dispatch(session, IngestionStep.APPLY_RESOLUTION, 1,
                    commandId -> applyResolutionCommand(session, commandId, 1));

            case APPLY_RESOLUTION -> dispatch(session, IngestionStep.PROVISION_CATEGORIES, 1,
                    commandId -> new ProvisionCategoriesCommand(session.getSessionId(), commandId, 1,
                            CashFlowId.of(session.getCashFlowId()), null));

            case PROVISION_CATEGORIES -> dispatch(session, IngestionStep.IMPORT, 1,
                    commandId -> new ImportRowsCommand(session.getSessionId(), commandId, 1,
                            CashFlowId.of(session.getCashFlowId()), DEFAULT_BATCH_SIZE,
                            DEFAULT_PROGRESS_EVERY));

            case IMPORT -> dispatch(session, IngestionStep.MARK_IMPORTED, 1,
                    commandId -> new MarkImportedCommand(session.getSessionId(), commandId, 1,
                            reply.outcome() instanceof RowsImported imported
                                    ? imported.pairs() : List.of()));

            // The balance check is silent when the statement carried a balance, and absent when it did
            // not - it adds no phase either way, because the import is finished and the money is in.
            case MARK_IMPORTED -> session.statementCarriesBalance()
                    ? dispatch(session, IngestionStep.CONFIRM_BALANCE, 1,
                    commandId -> confirmBalanceCommand(session, commandId, 1))
                    : new Finish(terminalPhaseOf(session));

            case CONFIRM_BALANCE -> new Finish(terminalPhaseOf(session));

            // The compensation chain, one step at a time.
            case UNIMPORT -> session.getCompensations().learnedPatternIds().isEmpty()
                    ? dispatch(session, IngestionStep.DISCARD_ROWS, 1,
                    commandId -> new DiscardRowsCommand(session.getSessionId(), commandId, 1))
                    : dispatch(session, IngestionStep.UNLEARN, 1,
                    commandId -> new ForgetLearnedCommand(session.getSessionId(), commandId, 1,
                            CashFlowId.of(session.getCashFlowId()),
                            session.getCompensations().learnedPatternIds(), List.of()));

            case UNLEARN -> dispatch(session, IngestionStep.DISCARD_ROWS, 1,
                    commandId -> new DiscardRowsCommand(session.getSessionId(), commandId, 1));

            case DISCARD_ROWS -> new Finish(IngestionPhase.COMPENSATED);
        };
    }

    /**
     * The two-pass decision, and the reason RESOLVE runs twice.
     *
     * <p>Pass one uses only the free ladder. If it settled everything, <b>the model is never asked at
     * all</b> - the module this replaces calls the classifier for the whole session, always, without
     * knowing whether it is needed. If anything is left open, pass two gets the model's suggestions for
     * exactly those groups, and only what is still open after <i>that</i> can become a question.
     */
    private NextAction afterResolve(IngestionSessionEntity session, StepReply reply,
                                    StepRecord running, Instant now) {
        List<GroupSummary> open = reply.outcome() instanceof CategoriesResolved resolved
                ? resolved.open() : List.of();

        if (open.isEmpty()) {
            return dispatch(session, IngestionStep.APPLY_RESOLUTION, 1,
                    commandId -> applyResolutionCommand(session, commandId, 1));
        }
        if (passOf(session) == 1) {
            return dispatch(session, IngestionStep.CLASSIFY, 1,
                    commandId -> new ClassifyGroupsCommand(session.getSessionId(), commandId, 1,
                            CashFlowId.of(session.getCashFlowId()), session.getDetectedLanguage(),
                            open.stream().map(GroupSummary::key).toList(),
                            CategorySnapshot.empty()));
        }

        MaterialityFilter.Outcome filtered =
                materialityFilter.apply(openGroupRecordsOf(session, open), session.getPolicy(), now);
        if (filtered.asksNothing()) {
            return dispatch(session, IngestionStep.APPLY_RESOLUTION, 1,
                    commandId -> applyResolutionCommand(session, commandId, 1));
        }
        return new Ask(filtered.questions(), filtered.autoResolved());
    }

    // ——————————————————————————————————————————————————————————— helpers

    /**
     * Which terminal phase this session ends in.
     *
     * <p>Read from the counters rather than from the last reply, because the decision is about the
     * whole import and the last reply may be a balance check. A partial import is a <b>result</b>: 387
     * of 402 rows in the cash flow is a state the owner can attest the rest of, not a failure.
     */
    private static IngestionPhase terminalPhaseOf(IngestionSessionEntity session) {
        return session.getCounters() != null && session.getCounters().failedToImport() > 0
                ? IngestionPhase.PARTIALLY_IMPORTED
                : IngestionPhase.IMPORTED;
    }

    /** Which RESOLVE pass is running: one before CLASSIFY has been asked, two after. */
    private static int passOf(IngestionSessionEntity session) {
        boolean classifyWasDispatched = session.getSteps().stream()
                .anyMatch(step -> step.step() == IngestionStep.CLASSIFY);
        return classifyWasDispatched ? 2 : 1;
    }

    private static int occurrenceOf(IngestionSessionEntity session, IngestionStep step) {
        return step == IngestionStep.RESOLVE ? passOf(session) : 1;
    }

    private static NextAction dispatchResolve(IngestionSessionEntity session, int pass,
                                              List<com.multi.vidulum.ingestion_conductor.api.value.Suggestion> suggestions) {
        return dispatch(session, IngestionStep.RESOLVE, pass,
                    commandId -> resolveCommand(session, commandId, 1, pass, suggestions));
    }

    private static ResolveCategoriesCommand resolveCommand(
            IngestionSessionEntity session, String commandId, int attempt, int pass,
            List<com.multi.vidulum.ingestion_conductor.api.value.Suggestion> suggestions) {
        return new ResolveCategoriesCommand(session.getSessionId(), commandId, attempt,
                CashFlowId.of(session.getCashFlowId()), pass,
                session.getGroups().stream().map(IngestionSaga::summaryOf).toList(),
                CategorySnapshot.empty(), pass == 1 ? List.of() : suggestions);
    }

    private static ClassifyGroupsCommand classifyCommand(IngestionSessionEntity session,
                                                         String commandId, int attempt) {
        return new ClassifyGroupsCommand(session.getSessionId(), commandId, attempt,
                CashFlowId.of(session.getCashFlowId()), session.getDetectedLanguage(),
                session.getGroups().stream()
                        .filter(group -> !group.isResolved())
                        .map(group -> new GroupKey(group.groupKey()))
                        .toList(),
                CategorySnapshot.empty());
    }

    private static ApplyResolutionCommand applyResolutionCommand(IngestionSessionEntity session,
                                                                 String commandId, int attempt) {
        Map<GroupKey, Resolution> settled = new java.util.LinkedHashMap<>();
        for (GroupRecord group : session.getGroups()) {
            if (group.isResolved()) {
                settled.put(new GroupKey(group.groupKey()), group.resolution());
            }
        }
        return new ApplyResolutionCommand(session.getSessionId(), commandId, attempt, settled);
    }

    private static ConfirmBalanceCommand confirmBalanceCommand(IngestionSessionEntity session,
                                                               String commandId, int attempt) {
        return new ConfirmBalanceCommand(session.getSessionId(), commandId, attempt,
                CashFlowId.of(session.getCashFlowId()),
                session.getStatementLastOperationDate(), session.getStatementBalance(),
                BalanceSource.FROM_STATEMENT,
                // Never without the owner's explicit consent: an adjustment is a real transaction in
                // their cash flow with no counterpart at the bank.
                false);
    }

    private static GroupSummary summaryOf(GroupRecord group) {
        return new GroupSummary(new GroupKey(group.groupKey()), group.type(), group.rowCount(),
                group.total(), group.samples(), null, null, null, false, group.valueShare());
    }

    /** The session's own record of the groups a resolve pass reported still open. */
    private static List<GroupRecord> openGroupRecordsOf(IngestionSessionEntity session,
                                                        List<GroupSummary> open) {
        List<String> openKeys = open.stream().map(summary -> summary.key().value()).toList();
        List<GroupRecord> known = session.getGroups().stream()
                .filter(group -> openKeys.contains(group.groupKey()))
                .toList();
        if (!known.isEmpty()) {
            return known;
        }
        // A session that has not recorded its groups yet still has to be answerable - the summaries in
        // the reply are what the filter needs, and they carry everything it reads.
        return open.stream()
                .map(summary -> new GroupRecord(summary.key().value(), summary.type(),
                        summary.rowCount(), summary.total(), summary.samples(), summary.valueShare(),
                        null, null, null))
                .toList();
    }

    /**
     * Builds the command with the id derived for this step occurrence.
     *
     * <p>The attempt is not a parameter here: it belongs to the command the caller builds, and passing
     * it twice would let the two disagree.
     */
    private static NextAction dispatch(IngestionSessionEntity session, IngestionStep step,
                                       int occurrence,
                                       java.util.function.Function<String, StepCommand> build) {
        return new Dispatch(build.apply(commandId(session, step, occurrence)));
    }

    /** Stable across retries, distinct per occurrence - see the class note. */
    public static String commandId(IngestionSessionEntity session, IngestionStep step, int occurrence) {
        return session.getSessionId() + ":" + step + ":" + occurrence;
    }

    /** New for every attempt, so each one gets its own record. */
    public static String stepId(IngestionSessionEntity session, IngestionStep step, int occurrence,
                                int attempt) {
        return commandId(session, step, occurrence) + "#" + attempt;
    }

    /** When the recovery scheduler should consider a step lost. */
    public Instant deadlineFor(Instant startedAt) {
        return startedAt.plus(stepTimeout);
    }

    /** When an import may no longer be taken back. */
    public static Instant rollbackDeadline(Instant importedAt) {
        return importedAt.plus(ROLLBACK_WINDOW);
    }
}
