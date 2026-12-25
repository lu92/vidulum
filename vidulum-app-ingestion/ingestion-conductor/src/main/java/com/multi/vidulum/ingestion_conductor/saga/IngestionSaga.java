package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.CategoriesResolved;
import com.multi.vidulum.ingestion_conductor.api.GroupsClassified;
import com.multi.vidulum.ingestion_conductor.api.RowsImported;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;
import com.multi.vidulum.ingestion_conductor.api.value.Suggestion;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.ingestion_conductor.domain.StepRecord;
import com.multi.vidulum.ingestion_conductor.policy.MaterialityFilter;
import com.multi.vidulum.ingestion_conductor.policy.OpenGroupRecords;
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
 * <h2>What it decides, and what it asks somebody else</h2>
 *
 * <p>It decides <b>which step happens next</b> and nothing more. Three things it deliberately does not
 * know, each of which changes for its own reason:
 *
 * <dl>
 *   <dt>{@link SagaInstructions}</dt>
 *   <dd><b>What an instruction carries</b>, and what identifies it. Adding a field to a command touches
 *       that file, not this one - which is why this class names no instruction type but
 *       {@link SagaInstruction} itself.</dd>
 *
 *   <dt>{@link com.multi.vidulum.ingestion_conductor.policy.MaterialityFilter} +
 *       {@link com.multi.vidulum.ingestion_conductor.policy.OpenGroupRecords}</dt>
 *   <dd><b>Which open groups are worth a question.</b> The saga decides only <i>that</i> the owner is
 *       asked; the filter decides how many and about what, and {@code OpenGroupRecords} decides what
 *       the filter is shown.</dd>
 *
 *   <dt>{@link IngestionSessionEntity}</dt>
 *   <dd><b>What the session holds.</b> Questions about its own lists - {@code settledGroups()},
 *       {@code unresolvedGroupKeys()}, {@code resolvePass()}, {@code statementCarriesBalance()} - are
 *       answered there rather than by static helpers here taking a session as their only argument.</dd>
 * </dl>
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
 * layer 3  it failed: retry, work around, or undo            afterFailure(...)
 * layer 4  it succeeded: which step comes next                afterSuccess(...)
 * </pre>
 *
 * <p>Layers 3 and 4 are two sections rather than one because they are two decisions with nothing in
 * common: the failure path reads {@code maxAttempts} and knows nothing about the order of the
 * process, and the success path <b>is</b> the order of the process and never looks at an attempt
 * number. {@link #next} already separates them - {@code FAILED} and {@code SUCCEEDED} go to different
 * methods - so one heading over both contradicted the entry point.
 *
 * <h2>Where the ids come from, and why it matters</h2>
 *
 * <p>Both ids are <b>derived</b> rather than generated, so the function stays pure and - more
 * importantly - so that retrying is correct by construction:
 *
 * <pre>
 * instructionId = {sessionId}:{step}:{occurrence}            same across every attempt
 * stepId        = {sessionId}:{step}:{occurrence}#{attempt}  new for each attempt
 * </pre>
 *
 * <p>A retry reuses the instruction id, which is what lets a worker recognise a repeat; each attempt
 * still gets its own record, which is what lets a stale reply be told apart from a current one.
 *
 * <p>Both are derived in {@link SagaInstructions}, because an instruction's identity is part of
 * building it. {@link #instructionId} and {@link #stepId} stay here as delegates for the callers that
 * address the saga by name - the two command handlers writing a {@link StepRecord}, and the tests.
 */
public final class IngestionSaga {

    /** Until task K13 externalises it. */
    public static final int DEFAULT_MAX_ATTEMPTS = 3;
    /** How long a step may go unanswered before the recovery scheduler treats it as lost (W3). */
    public static final Duration DEFAULT_STEP_TIMEOUT = Duration.ofMinutes(5);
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
        return new Dispatch(SagaInstructions.validateRows(session, rows, ownedAccounts));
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

    // ——————————————————————————————— layer 3: the step failed - retry, work around, or undo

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
     * attempt and the step id change. Three steps cannot be rebuilt from the session alone, and
     * {@link SagaInstructions#rebuildableFromTheSession} says which - VALIDATE carries the rows, LEARN
     * the owner's answers, and PARSE has no instruction at all.
     */
    private NextAction retry(IngestionSessionEntity session, StepRecord running) {
        if (!SagaInstructions.rebuildableFromTheSession(running.step())) {
            return new Ignore("retrying " + running.step() + " is the caller's to rebuild");
        }
        return new Dispatch(SagaInstructions.forStep(session, running.step(), running.attempt() + 1));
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
            chain.add(SagaInstructions.forStep(session, IngestionStep.UNIMPORT, 1));
        }
        if (!compensations.learnedPatternIds().isEmpty()) {
            chain.add(SagaInstructions.forStep(session, IngestionStep.UNLEARN, 1));
        }
        chain.add(SagaInstructions.forStep(session, IngestionStep.DISCARD_ROWS, 1));
        return new Compensate(chain, cause);
    }

    // ——————————————————————————— layer 4: the step succeeded - the order of the process

    /**
     * The step succeeded; this is where the order of the process lives.
     *
     * <p>Thirteen arms, twelve of them a single line, and the whole order readable top to bottom. That
     * is the point of keeping it one switch: the module this family replaces spreads the same order
     * across three state machines that diverge in the combinations nobody wrote down.
     *
     * <p>Three arms hand off to a named method instead of naming the next step, and they are exactly
     * the three places where the answer <b>depends</b> on something: RESOLVE on whether the free ladder
     * settled everything, MARK_IMPORTED on whether the bank sent a balance, UNIMPORT on whether
     * anything was learned. UNIMPORT is also the only arm longer than a line, for the same reason.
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

            case IMPORT -> new Dispatch(SagaInstructions.markImported(session, importedPairsIn(reply)));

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
        if (session.resolvePass() == 1) {
            return askTheModelAbout(session, open);
        }
        return askTheOwnerAboutWhatMatters(session, open, now);
    }

    /** Only the groups the free ladder could not settle - never the whole statement. */
    private static NextAction askTheModelAbout(IngestionSessionEntity session, List<GroupSummary> open) {
        return new Dispatch(SagaInstructions.classifyGroups(session, open));
    }

    /**
     * At most seven questions, and only about groups that carry weight.
     *
     * <p>Two decisions, and only the first is the saga's: <b>that</b> the owner is asked at all. How
     * many and about what belongs to {@code MaterialityFilter}, and what the filter is shown to
     * {@code OpenGroupRecords} - the session's own records when it has them, the reply's summaries
     * when it does not.
     *
     * <p>When the policy asks nothing - AUTOPILOT, or every open group below the confidence floor - the
     * process carries straight on and the owner reviews the provisional categories after the import.
     */
    private NextAction askTheOwnerAboutWhatMatters(IngestionSessionEntity session,
                                                   List<GroupSummary> open, Instant now) {
        MaterialityFilter.Outcome filtered =
                materialityFilter.apply(OpenGroupRecords.of(session.getGroups(), open),
                        session.getPolicy(), now);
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

    // ——————————————————————————————————————————————————— dispatching, via SagaInstructions

    /**
     * The next step's first attempt.
     *
     * <p>The one place a forward step is dispatched, so the attempt number cannot drift apart between
     * here and {@link #retry}. What the instruction <i>contains</i> is {@link SagaInstructions}'
     * business - this file only decides that the step happens.
     */
    private static NextAction dispatchNext(IngestionSessionEntity session, IngestionStep step) {
        return new Dispatch(SagaInstructions.forStep(session, step, 1));
    }

    /** One of RESOLVE's two occurrences - the pass number is part of the instruction id, not a retry. */
    private static NextAction dispatchResolve(IngestionSessionEntity session, int pass,
                                              List<Suggestion> suggestions) {
        return new Dispatch(SagaInstructions.resolveCategories(session, pass, 1, suggestions));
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

    /**
     * Stable across retries, distinct per occurrence - see the class note.
     *
     * <p>Derived in {@link SagaInstructions}, where an instruction is built; kept public here because
     * three callers address the saga by name - the two command handlers writing a {@code StepRecord},
     * and the tests.
     */
    public static String instructionId(IngestionSessionEntity session, IngestionStep step, int occurrence) {
        return SagaInstructions.instructionId(session, step, occurrence);
    }

    /** New for every attempt, so each one gets its own record. */
    public static String stepId(IngestionSessionEntity session, IngestionStep step, int occurrence,
                                int attempt) {
        return SagaInstructions.stepId(session, step, occurrence, attempt);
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
