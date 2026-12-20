package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.CategoriesResolved;
import com.multi.vidulum.ingestion_conductor.api.GroupsClassified;
import com.multi.vidulum.ingestion_conductor.api.RowsImported;
import com.multi.vidulum.ingestion_conductor.api.saga.apply_resolution.ApplyResolution;
import com.multi.vidulum.ingestion_conductor.api.saga.classify_groups.ClassifyGroups;
import com.multi.vidulum.ingestion_conductor.api.saga.compensate_import.CompensateImport;
import com.multi.vidulum.ingestion_conductor.api.saga.confirm_balance.ConfirmBalance;
import com.multi.vidulum.ingestion_conductor.api.saga.discard_rows.DiscardRows;
import com.multi.vidulum.ingestion_conductor.api.saga.forget_learned.ForgetLearned;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRows;
import com.multi.vidulum.ingestion_conductor.api.saga.mark_imported.MarkImported;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRows;
import com.multi.vidulum.ingestion_conductor.api.value.BalanceSource;
import com.multi.vidulum.ingestion_conductor.api.value.CategorySnapshot;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.api.value.Suggestion;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The whole decision-making of an ingestion, as a function.
 *
 * <p><b>No repository, no Kafka, no clock in a field.</b> It decides; it does not act. Nothing here
 * saves a session, sends a message or reads a row - the caller applies the returned {@link NextAction}
 * and writes down what happened. That split is what makes "what would the saga do if…" answerable
 * without a running system, which is why its whole transition table is a one-second unit test instead
 * of a scenario with Docker.
 *
 * <h2>The vocabulary</h2>
 *
 * <dl>
 *   <dt><b>worker</b></dt>
 *   <dd>One of the four modules that do the actual work - {@code ingestion-staging},
 *       {@code -classification}, {@code -category-resolution}, {@code -cashflow-writer}. The saga never
 *       names one: it produces a {@link SagaInstruction}, and whichever module implements that instruction's
 *       socket answers it. That is what makes a worker replaceable.</dd>
 *
 *   <dt><b>step</b></dt>
 *   <dd>One unit of work in the process: VALIDATE, RESOLVE, IMPORT and so on. The saga's entire job is
 *       deciding which step comes next.</dd>
 *
 *   <dt><b>step reply</b></dt>
 *   <dd>A worker's answer to one instruction - {@link StepReply}. One envelope for all thirteen steps,
 *       because what the conductor does with an answer is the same whichever step produced it.</dd>
 *
 *   <dt><b>occurrence</b></dt>
 *   <dd>Which <i>time</i> a step is being run on purpose. Only RESOLVE has two: the free ladder, then
 *       the ladder again with the model's suggestions. Two occurrences are two different instructions, not
 *       a retry of one.</dd>
 *
 *   <dt><b>attempt</b></dt>
 *   <dd>Which <i>try</i> of one occurrence. A timeout gives attempt two of the same instruction - same
 *       instruction id, new step id.</dd>
 *
 *   <dt><b>stale reply</b></dt>
 *   <dd>An answer that arrives after the attempt it belongs to has been superseded, or a second copy of
 *       one already handled. A broker redelivers and a recovery races a late answer, so all of these
 *       must be <b>harmless rather than exceptional</b>: they come back as {@link NextAction.Ignore}.</dd>
 * </dl>
 *
 * <h2>How to read {@link #next}</h2>
 *
 * <pre>
 * layer 1  does this reply concern the running step at all?   reasonToIgnore(...)
 * layer 2  how did the step end?                              switch on StepStatus
 * layer 3  which step was it, so which comes next?            afterSuccess / afterFailure
 * </pre>
 *
 * <h2>Where the ids come from, and why it matters</h2>
 *
 * <p>Both ids are <b>derived</b> rather than generated, so the function stays pure and - more
 * importantly - so that retrying is correct by construction:
 *
 * <pre>
 * instructionId = {sessionId}:{step}:{occurrence}           same across every attempt
 * stepId    = {sessionId}:{step}:{occurrence}#{attempt} new for each attempt
 * </pre>
 *
 * A retry reuses the instruction id, which is what lets a worker recognise a repeat; each attempt still
 * gets its own record, which is what lets a stale reply be told apart from a current one.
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
     * instruction that carries row data - everything after it travels by reference - so a {@code start}
     * that could not see the rows could not build the only instruction it exists to build. Parsing itself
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
        return new Dispatch(new ValidateRows(session.getSessionId(),
                instructionId(session, IngestionStep.VALIDATE, 1), 1,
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
        Optional<NextAction> notAboutTheRunningStep = reasonToIgnore(session, reply);
        if (notAboutTheRunningStep.isPresent()) {
            return notAboutTheRunningStep.get();
        }
        StepRecord running = session.currentStep().orElseThrow();

        return switch (reply.status()) {
            case PARTIAL -> progressOnARunningStep(reply);
            case REJECTED -> refusedForGood(reply);
            case FAILED -> afterFailure(session, reply, running);
            case SUCCEEDED -> afterSuccess(session, reply, now);
        };
    }

    // ——————————————————————————————————————————————————— layer 1: is this reply even ours?

    /**
     * Why this reply should change nothing, or empty when it concerns the step that is running.
     *
     * <p>Four situations, all of them ordinary: a broker redelivers, retention removes a session while
     * a worker is still talking about it, and a recovery can race a late answer. None of them is an
     * error, so none of them throws - the caller writes nothing and consumes the next message.
     */
    private static Optional<NextAction> reasonToIgnore(IngestionSessionEntity session, StepReply reply) {
        if (session == null) {
            return Optional.of(noSuchSession(reply));
        }
        if (reply == null) {
            return Optional.of(new Ignore("no reply to act on"));
        }
        Optional<StepRecord> running = session.currentStep();
        if (running.isEmpty()) {
            return Optional.of(noStepIsRunning(reply));
        }
        if (!running.get().instructionId().equals(reply.instructionId())) {
            return Optional.of(aReplyToSomeOtherCommand(running.get(), reply));
        }
        if (!running.get().stepId().equals(reply.stepId())) {
            return Optional.of(aSupersededAttempt(running.get(), reply));
        }
        return Optional.empty();
    }

    /** Retention removed it, or it never was. A listener that threw here would stop consuming for everybody. */
    private static Ignore noSuchSession(StepReply reply) {
        return new Ignore("unknown session " + (reply == null ? "?" : reply.sessionId()));
    }

    /** The step this answers was closed already - the answer arrived after the saga moved on. */
    private static Ignore noStepIsRunning(StepReply reply) {
        return new Ignore("no step is running; reply for " + reply.step() + " is late");
    }

    /** A duplicate, or an answer to a instruction from earlier in the process. */
    private static Ignore aReplyToSomeOtherCommand(StepRecord running, StepReply reply) {
        return new Ignore("reply carries instructionId " + reply.instructionId()
                + " but " + running.instructionId() + " is running - duplicate or stale");
    }

    /**
     * The same instruction, an earlier try.
     *
     * <p>The instruction id is identical across retries by design, so <b>only the step id</b> can tell
     * attempt two's answer from attempt three's.
     */
    private static Ignore aSupersededAttempt(StepRecord running, StepReply reply) {
        return new Ignore("reply is for attempt " + reply.stepId()
                + " and " + running.stepId() + " is current");
    }

    // ——————————————————————————————————————————————————— layer 2: how did the step end?

    /**
     * Progress, not an ending.
     *
     * <p>The import reports every {@code progressEvery} rows so the screen can move. The step is still
     * running, so there is no next step to decide - the caller records the numbers and waits.
     */
    private static Ignore progressOnARunningStep(StepReply reply) {
        return new Ignore("progress on " + reply.step() + ", still running");
    }

    /**
     * Not allowed, as opposed to went wrong.
     *
     * <p>A closed cash flow or an attested month will refuse again, so there is nothing to retry: this
     * is the distinction the whole retry policy rests on.
     */
    private static Fail refusedForGood(StepReply reply) {
        return new Fail(reply.failure());
    }

    // ——————————————————————————————————————————————————— layer 3: which step comes next?

    /**
     * Something went wrong. Try again, work around it, or undo what has been done.
     *
     * <p>The order of the three is the policy: a retryable failure with attempts left is retried;
     * CLASSIFY is the one step whose exhaustion is worked around rather than fatal; everything else
     * compensates.
     */
    private NextAction afterFailure(IngestionSessionEntity session, StepReply reply,
                                    StepRecord running) {
        Failure failure = reply.failure();
        if (failure.retryable() && running.attempt() < maxAttempts) {
            return retry(session, running);
        }
        if (reply.step() == IngestionStep.CLASSIFY) {
            return carryOnWithoutTheModel(session);
        }
        return compensate(session, failure);
    }

    /**
     * A dead classifier must not cost the import.
     *
     * <p>The free ladder settled what it could; the rest goes to the policy's fallback and the owner
     * reviews it afterwards, with the money already in the cash flow. The module this family replaces
     * has no such branch - a failed classification leaves the session claiming it still has unmapped
     * categories, and the import never starts.
     */
    private static NextAction carryOnWithoutTheModel(IngestionSessionEntity session) {
        return dispatchResolve(session, 2, List.of());
    }

    /**
     * The same instruction again, one attempt later.
     *
     * <p><b>The same instruction id</b>, which is what lets the worker recognise a repeat - only the
     * attempt and the step id change. Two steps cannot be rebuilt from the session alone, and
     * {@link #rebuildableFromTheSession} says which.
     */
    private NextAction retry(IngestionSessionEntity session, StepRecord running) {
        if (!rebuildableFromTheSession(running.step())) {
            return new Ignore("retrying " + running.step() + " is the caller's to rebuild");
        }
        return new Dispatch(instructionFor(session, running.step(), running.attempt() + 1));
    }

    /**
     * Undo what this session created, in order.
     *
     * <p>UNIMPORT, then UNLEARN, then DISCARD_ROWS - and only the parts that exist. The chain is
     * dispatched one at a time by the caller, because forgetting what an import taught before undoing
     * the import itself would leave a pattern learned from something that no longer exists.
     */
    private static NextAction compensate(IngestionSessionEntity session, Failure cause) {
        List<SagaInstruction> chain = new ArrayList<>();
        var compensations = session.getCompensations();
        if (!compensations.importedCashChangeIds().isEmpty()
                || !compensations.createdCategoryNames().isEmpty()) {
            chain.add(instructionFor(session, IngestionStep.UNIMPORT, 1));
        }
        if (!compensations.learnedPatternIds().isEmpty()) {
            chain.add(instructionFor(session, IngestionStep.UNLEARN, 1));
        }
        chain.add(instructionFor(session, IngestionStep.DISCARD_ROWS, 1));
        return new Compensate(chain, cause);
    }

    /**
     * The step succeeded; this is where the order of the process lives.
     *
     * <p>Every arm is one line, and the ones that are not - RESOLVE, MARK_IMPORTED, UNIMPORT - are the
     * three places where what comes next genuinely depends on something.
     */
    private NextAction afterSuccess(IngestionSessionEntity session, StepReply reply, Instant now) {
        return switch (reply.step()) {
            // PARSE is answered in process and never replies, so this arm is unreachable in practice;
            // it exists because the switch is exhaustive and VALIDATE cannot be rebuilt here anyway.
            case PARSE -> new Ignore("PARSE runs in process and the rows are the caller's to send");

            case VALIDATE -> dispatchResolve(session, 1, List.of());

            case RESOLVE -> afterResolve(session, reply, now);

            case CLASSIFY -> dispatchResolve(session, 2, suggestionsIn(reply));

            // Remembering comes before applying, because the second statement from the same bank
            // asking nothing is the largest saving after grouping.
            case LEARN -> dispatchNext(session, IngestionStep.APPLY_RESOLUTION);

            case APPLY_RESOLUTION -> dispatchNext(session, IngestionStep.PROVISION_CATEGORIES);

            case PROVISION_CATEGORIES -> dispatchNext(session, IngestionStep.IMPORT);

            case IMPORT -> new Dispatch(new MarkImported(session.getSessionId(),
                    instructionId(session, IngestionStep.MARK_IMPORTED, 1), 1, importedPairsIn(reply)));

            case MARK_IMPORTED -> afterTheMoneyIsIn(session);

            case CONFIRM_BALANCE -> new Finish(terminalPhaseOf(session));

            case UNIMPORT -> session.getCompensations().learnedPatternIds().isEmpty()
                    ? dispatchNext(session, IngestionStep.DISCARD_ROWS)
                    : dispatchNext(session, IngestionStep.UNLEARN);

            case UNLEARN -> dispatchNext(session, IngestionStep.DISCARD_ROWS);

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
    private NextAction afterResolve(IngestionSessionEntity session, StepReply reply, Instant now) {
        List<GroupSummary> open = openGroupsIn(reply);

        if (open.isEmpty()) {
            return dispatchNext(session, IngestionStep.APPLY_RESOLUTION);
        }
        if (passOf(session) == 1) {
            return askTheModelAbout(session, open);
        }
        return askTheOwnerAboutWhatMatters(session, open, now);
    }

    /** Only the groups the free ladder could not settle - never the whole statement. */
    private static NextAction askTheModelAbout(IngestionSessionEntity session, List<GroupSummary> open) {
        return new Dispatch(new ClassifyGroups(session.getSessionId(),
                instructionId(session, IngestionStep.CLASSIFY, 1), 1,
                CashFlowId.of(session.getCashFlowId()), session.getDetectedLanguage(),
                open.stream().map(GroupSummary::key).toList(),
                CategorySnapshot.empty()));
    }

    /**
     * At most seven questions, and only about groups that carry weight.
     *
     * <p>When the policy asks nothing - AUTOPILOT, or every open group below the confidence floor - the
     * process carries straight on and the owner reviews the provisional categories after the import.
     */
    private NextAction askTheOwnerAboutWhatMatters(IngestionSessionEntity session,
                                                   List<GroupSummary> open, Instant now) {
        MaterialityFilter.Outcome filtered =
                materialityFilter.apply(openGroupRecordsOf(session, open), session.getPolicy(), now);
        return filtered.asksNothing()
                ? dispatchNext(session, IngestionStep.APPLY_RESOLUTION)
                : new Ask(filtered.questions(), filtered.autoResolved());
    }

    /**
     * The import is done; whether anything else happens depends on the bank.
     *
     * <p>A statement that carried a balance gets checked against it silently. One that did not leaves
     * the session finished with an empty check - the owner is asked separately, and <b>no extra phase
     * is added either way</b>, because the money is in the cash flow and waiting for a checksum must
     * not look like an unfinished import.
     */
    private static NextAction afterTheMoneyIsIn(IngestionSessionEntity session) {
        return session.statementCarriesBalance()
                ? dispatchNext(session, IngestionStep.CONFIRM_BALANCE)
                : new Finish(terminalPhaseOf(session));
    }

    // ——————————————————————————————————————————————————— building the instructions

    /**
     * The next step's first attempt.
     *
     * <p>The one place a forward step is dispatched, so the id derivation and the attempt number
     * cannot drift apart between here and {@link #retry}.
     */
    private static NextAction dispatchNext(IngestionSessionEntity session, IngestionStep step) {
        return new Dispatch(instructionFor(session, step, 1));
    }

    /**
     * Every instruction that can be rebuilt from the session alone.
     *
     * <p><b>One place, used by both the forward path and the retry.</b> It used to be two: each instruction
     * was constructed once in {@code afterSuccess} with attempt 1 and again in {@code retry} with the
     * next attempt, differing in nothing else - and two places building one object is the shape of
     * defect this codebase already has a rule about.
     *
     * @throws IllegalArgumentException for the two steps that carry data the session does not keep -
     *                                 callers check {@link #rebuildableFromTheSession} first
     */
    private static SagaInstruction instructionFor(IngestionSessionEntity session, IngestionStep step,
                                          int attempt) {
        String instructionId = instructionId(session, step, occurrenceOf(session, step));
        CashFlowId cashFlowId = CashFlowId.of(session.getCashFlowId());

        return switch (step) {
            case RESOLVE -> resolveCommand(session, instructionId, attempt, passOf(session), List.of());

            case CLASSIFY -> new ClassifyGroups(session.getSessionId(), instructionId, attempt,
                    cashFlowId, session.getDetectedLanguage(), unresolvedGroupKeysOf(session),
                    CategorySnapshot.empty());

            case APPLY_RESOLUTION -> new ApplyResolution(session.getSessionId(), instructionId,
                    attempt, settledGroupsOf(session));

            case PROVISION_CATEGORIES -> new ProvisionCategories(session.getSessionId(),
                    instructionId, attempt, cashFlowId, null);

            case IMPORT -> new ImportRows(session.getSessionId(), instructionId, attempt,
                    cashFlowId, DEFAULT_BATCH_SIZE, DEFAULT_PROGRESS_EVERY);

            // Retried empty on purpose: the pairs belong to the IMPORT reply, and marking a row that is
            // already marked is a no-op, so a resumed step loses nothing.
            case MARK_IMPORTED -> new MarkImported(session.getSessionId(), instructionId, attempt,
                    List.of());

            case CONFIRM_BALANCE -> new ConfirmBalance(session.getSessionId(), instructionId,
                    attempt, cashFlowId, session.getStatementLastOperationDate(),
                    session.getStatementBalance(), BalanceSource.FROM_STATEMENT,
                    // Never without the owner's explicit consent: an adjustment is a real transaction
                    // in their cash flow with no counterpart at the bank.
                    false);

            case UNIMPORT -> new CompensateImport(session.getSessionId(), instructionId, attempt,
                    cashFlowId, importedCashChangeIdsOf(session), List.of());

            case UNLEARN -> new ForgetLearned(session.getSessionId(), instructionId, attempt,
                    cashFlowId, session.getCompensations().learnedPatternIds(), List.of());

            case DISCARD_ROWS -> new DiscardRows(session.getSessionId(), instructionId, attempt);

            // VALIDATE carries 402 rows and LEARN the owner's answers; neither is on the session, so
            // only the caller that still holds them can build these.
            case VALIDATE, LEARN, PARSE -> throw new IllegalArgumentException(
                    step + " cannot be rebuilt from the session - see rebuildableFromTheSession");
        };
    }

    /**
     * Whether a step's instruction can be rebuilt without the data that produced it.
     *
     * <p>VALIDATE carries the 402 rows and LEARN the owner's answers. PARSE has no instruction at all -
     * intake is a leaf the conductor calls in process.
     */
    private static boolean rebuildableFromTheSession(IngestionStep step) {
        return switch (step) {
            case VALIDATE, LEARN, PARSE -> false;
            case RESOLVE, CLASSIFY, APPLY_RESOLUTION, PROVISION_CATEGORIES, IMPORT, MARK_IMPORTED,
                 CONFIRM_BALANCE, UNIMPORT, UNLEARN, DISCARD_ROWS -> true;
        };
    }

    // ——————————————————————————————————————————————————— reading what a reply carried

    /**
     * The groups a resolve pass could not settle.
     *
     * <p>Empty for an outcome of another shape, which can only happen if a worker answered the wrong
     * thing - and an empty open list reads as "nothing left to decide", which is the safe way to be
     * wrong here: the process carries on rather than stopping to ask about nothing.
     */
    private static List<GroupSummary> openGroupsIn(StepReply reply) {
        return reply.outcome() instanceof CategoriesResolved resolved ? resolved.open() : List.of();
    }

    /** What the model suggested about the open groups. */
    private static List<Suggestion> suggestionsIn(StepReply reply) {
        return reply.outcome() instanceof GroupsClassified classified
                ? classified.suggestions() : List.of();
    }

    /** Which row became which cash change - what MARK_IMPORTED writes onto the rows. */
    private static List<ImportedPair> importedPairsIn(StepReply reply) {
        return reply.outcome() instanceof RowsImported imported ? imported.pairs() : List.of();
    }

    // ——————————————————————————————————————————————————— reading the session

    /** The groups still waiting for a category - what the model is asked about. */
    private static List<GroupKey> unresolvedGroupKeysOf(IngestionSessionEntity session) {
        return session.getGroups().stream()
                .filter(group -> !group.isResolved())
                .map(group -> new GroupKey(group.groupKey()))
                .toList();
    }

    /** The decisions to write onto the rows: 38 groups become 381 categorised rows. */
    private static Map<GroupKey, Resolution> settledGroupsOf(IngestionSessionEntity session) {
        Map<GroupKey, Resolution> settled = new LinkedHashMap<>();
        for (GroupRecord group : session.getGroups()) {
            if (group.isResolved()) {
                settled.put(new GroupKey(group.groupKey()), group.resolution());
            }
        }
        return settled;
    }

    /** What an undo would have to remove from the cash flow. */
    private static List<CashChangeId> importedCashChangeIdsOf(IngestionSessionEntity session) {
        return session.getCompensations().importedCashChangeIds().stream()
                .map(CashChangeId::of)
                .toList();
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

    /** One of RESOLVE's two occurrences - the pass number is part of the instruction id, not a retry. */
    private static NextAction dispatchResolve(IngestionSessionEntity session, int pass,
                                              List<Suggestion> suggestions) {
        return new Dispatch(resolveCommand(session, instructionId(session, IngestionStep.RESOLVE, pass),
                1, pass, suggestions));
    }

    private static ResolveCategories resolveCommand(
            IngestionSessionEntity session, String instructionId, int attempt, int pass,
            List<Suggestion> suggestions) {
        return new ResolveCategories(session.getSessionId(), instructionId, attempt,
                CashFlowId.of(session.getCashFlowId()), pass,
                session.getGroups().stream().map(IngestionSaga::summaryOf).toList(),
                CategorySnapshot.empty(), pass == 1 ? List.of() : suggestions);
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

    /** Stable across retries, distinct per occurrence - see the class note. */
    public static String instructionId(IngestionSessionEntity session, IngestionStep step, int occurrence) {
        return session.getSessionId() + ":" + step + ":" + occurrence;
    }

    /** New for every attempt, so each one gets its own record. */
    public static String stepId(IngestionSessionEntity session, IngestionStep step, int occurrence,
                                int attempt) {
        return instructionId(session, step, occurrence) + "#" + attempt;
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
