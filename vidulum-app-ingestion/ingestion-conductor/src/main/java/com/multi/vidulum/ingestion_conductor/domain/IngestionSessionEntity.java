package com.multi.vidulum.ingestion_conductor.domain;

import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.StepStatus;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.value.CategoryPlan;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The only record of an ingestion, from the first byte to the attestation.
 *
 * <p>The module this replaces keeps two: a staging session that watches everything <i>up to</i> the
 * import, and an import job from the import onwards. The baton is passed badly, and the measurements
 * are specific - {@code failImport()} clears {@code importJobId} at exactly the moment of failure, the
 * rollback never touches the session once, the session has a TTL and the job has none, and
 * {@code StagingSessionStatus.EXPIRED} is never assigned to anything.
 *
 * <p>Four of those are fixed by this one document, and three of the fixes are behaviour rather than
 * fields:
 *
 * <ul>
 *   <li><b>{@link #failure} is never cleared once recorded.</b> There is no method here that sets it
 *       back to null, including {@link #compensate}: knowing that a session was compensated must not
 *       cost the knowledge of what went wrong first.
 *   <li><b>Compensation lives in the same document as the progress</b>, so a rollback cannot leave a
 *       second record saying COMPLETED over an empty cash flow.
 *   <li><b>{@code EXPIRED} is assigned</b> by {@link #expire}, not faked by Mongo deleting the
 *       document. The TTL only removes sessions already in a terminal phase, after the rollback
 *       window - an expiry in the middle of a decision is a policy being applied, not a disappearance.
 *   <li>{@code steps[].instructionId} and {@code replyId} are at once the idempotency and the basis of
 *       recovery: a step with no reply past its deadline is resumable, and a reply for a instructionId
 *       that is no longer current is ignored.
 * </ul>
 *
 * <p>Rows are deliberately not in here - see {@link GroupRecord}.
 */
@Document("ingestion_sessions")
@Getter
@Builder(toBuilder = true)
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PUBLIC)
public class IngestionSessionEntity {

    @Id
    private String sessionId;

    @Indexed
    private String cashFlowId;

    @Indexed
    private String ownerId;

    // ——— where the data came from: correlation, not a dependency. The conductor never calls the
    // adapter; this application already created categories over its own loopback REST once.
    private String transformationId;
    private String originalFileName;
    private String detectedBank;
    private String detectedLanguage;
    private String detectedCountry;

    /** Idempotent start: the same bytes twice are the same session, not a second import. */
    @Indexed
    private String canonicalCsvSha256;

    @Indexed
    private IngestionPhase phase;

    /** A copy of the policy this run used, so an audit is repeatable. */
    private AutonomyPolicy policy;

    private Instant createdAt;
    private Instant lastModifiedAt;
    private Instant expiresAt;

    @Builder.Default
    private List<StepRecord> steps = new ArrayList<>();

    @Builder.Default
    private RowCounters counters = RowCounters.none();

    @Builder.Default
    private List<GroupRecord> groups = new ArrayList<>();

    @Builder.Default
    private List<DecisionRecord> decisions = new ArrayList<>();

    @Builder.Default
    private Compensations compensations = Compensations.nothingYet();

    private BalanceCheck balanceCheck;

    /** What RESOLVE decided has to exist in the cash flow - see recordCategoryPlan. */
    private CategoryPlan categoryPlan;

    /**
     * The balance the statement itself declared, when it carried one.
     *
     * <p>Null for a bank that does not publish it - Pekao does not, Nest does. When it is here, the
     * balance check costs the owner nothing: the saga dispatches CONFIRM_BALANCE on its own and never
     * asks. When it is null, the session finishes IMPORTED with an empty check and the owner is asked
     * separately, <b>about {@link #statementLastOperationDate} and never about today</b> - a balance
     * as of today would cover transactions the file does not contain, which then arrive in the next
     * statement and are counted twice.
     *
     * <p>Filled by the parser once the canonical format gains its eighteenth column (task S19). Until
     * then it stays null for every bank, and the balance branch below is reachable only from a test -
     * which is why it is written now rather than discovered later.
     */
    private Money statementBalance;

    /** The date of the last operation in the file - what a balance question is ever about. */
    private LocalDate statementLastOperationDate;

    /** Whether the bank told us the balance, so nobody has to ask the owner. */
    public boolean statementCarriesBalance() {
        return statementBalance != null && statementLastOperationDate != null;
    }

    /**
     * Why it failed. <b>Write-once.</b>
     *
     * <p>No method on this class clears it. That is the whole point of the field, and the one
     * behaviour a test must hold on to.
     */
    private Failure failure;

    @Version
    private Long version;

    public SessionId id() {
        return SessionId.of(sessionId);
    }

    /** The file this session was started from, typed - the text stays at the storage layer. */
    public Fingerprint canonicalCsvFingerprint() {
        return Fingerprint.fromStored(canonicalCsvSha256);
    }

    public boolean isTerminal() {
        return phase != null && phase.isTerminal();
    }

    public boolean hasFailed() {
        return failure != null;
    }

    /** Moves to a new phase. Refuses to leave a terminal one, because that is how two truths start. */
    public void moveTo(IngestionPhase next, Instant now) {
        Objects.requireNonNull(next, "phase is required");
        if (isTerminal() && phase != next) {
            throw new IllegalStateException(
                    "session " + sessionId + " is already " + phase + " and cannot become " + next);
        }
        this.phase = next;
        this.lastModifiedAt = now;
    }

    /** Records a step as started. A retry is a new record, not an overwrite of the old attempt. */
    public StepRecord beginStep(String stepId, IngestionStep step, int attempt, String instructionId,
                                Instant now, Instant deadline) {
        StepRecord record = StepRecord.started(stepId, step, attempt, instructionId, now, deadline);
        steps.add(record);
        this.lastModifiedAt = now;
        return record;
    }

    /** Closes the step identified by {@code stepId}; a reply for an unknown one changes nothing. */
    public void finishStep(String stepId, StepStatus status, String replyId, Failure stepFailure,
                           Instant now) {
        for (int i = 0; i < steps.size(); i++) {
            if (steps.get(i).stepId().equals(stepId)) {
                steps.set(i, steps.get(i).finished(status, replyId, stepFailure, now));
                this.lastModifiedAt = now;
                return;
            }
        }
    }

    public Optional<StepRecord> currentStep() {
        return steps.stream().filter(step -> step.finishedAt() == null).reduce((first, second) -> second);
    }

    public Optional<StepRecord> stepById(String stepId) {
        return steps.stream().filter(step -> step.stepId().equals(stepId)).findFirst();
    }

    /** Whether a reply belongs to the step that is actually running. */
    public boolean isCurrentInstruction(String instructionId) {
        return currentStep().map(step -> step.instructionId().equals(instructionId)).orElse(false);
    }

    /**
     * Whether this reply is for the attempt that is actually running.
     *
     * <p>Both ids, not just the instruction: the instruction id is the same across retries by design, so it
     * alone cannot tell attempt two's answer from attempt three's. A late answer to a superseded
     * attempt has to be harmless.
     */
    public boolean isCurrentReply(String stepId, String instructionId) {
        return currentStep()
                .map(step -> step.stepId().equals(stepId) && step.instructionId().equals(instructionId))
                .orElse(false);
    }

    /** Records the questions put to the owner. Appends, because a session may be asked more than once. */
    public void recordDecisions(List<DecisionRecord> asked, Instant now) {
        decisions.addAll(asked);
        this.lastModifiedAt = now;
    }

    /** Replaces one decision with its answered or auto-resolved form. */
    public void replaceDecision(DecisionRecord answered, Instant now) {
        for (int i = 0; i < decisions.size(); i++) {
            if (decisions.get(i).decisionId().equals(answered.decisionId())) {
                decisions.set(i, answered);
                this.lastModifiedAt = now;
                return;
            }
        }
    }

    /** Where the groups are settled as the resolution comes back. */
    public void replaceGroup(GroupRecord resolved, Instant now) {
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i).groupKey().equals(resolved.groupKey())) {
                groups.set(i, resolved);
                this.lastModifiedAt = now;
                return;
            }
        }
    }

    /**
     * Records the failure and moves to {@link IngestionPhase#FAILED}.
     *
     * <p>The first failure wins: a later one does not overwrite the reason the session got here, and
     * nothing sets this back to null.
     */
    public void fail(Failure cause, Instant now) {
        Objects.requireNonNull(cause, "a session cannot fail without a reason");
        if (this.failure == null) {
            this.failure = cause;
        }
        this.phase = IngestionPhase.FAILED;
        this.lastModifiedAt = now;
    }

    /**
     * Marks the session compensated - <b>without touching {@link #failure}</b>.
     *
     * <p>This is the method whose counterpart in the module being replaced clears the trail to the
     * cause at the exact moment somebody would want it.
     */
    public void compensate(Instant now) {
        if (phase == IngestionPhase.COMPENSATED) {
            throw new IllegalStateException("session " + sessionId + " is already compensated");
        }
        this.phase = IngestionPhase.COMPENSATED;
        this.lastModifiedAt = now;
    }

    /** Assigned by the scheduler, never by a TTL deleting the document. */
    public void expire(Instant now) {
        if (isTerminal()) {
            throw new IllegalStateException(
                    "session " + sessionId + " is already " + phase + " and cannot expire");
        }
        this.phase = IngestionPhase.EXPIRED;
        this.lastModifiedAt = now;
    }

    public void recordCounters(RowCounters updated, Instant now) {
        this.counters = updated;
        this.lastModifiedAt = now;
    }

    public void recordGroups(List<GroupRecord> discovered, Instant now) {
        this.groups = new ArrayList<>(discovered);
        this.lastModifiedAt = now;
    }

    public void recordCompensations(Compensations updated, Instant now) {
        this.compensations = updated;
        this.lastModifiedAt = now;
    }

    /**
     * The categories the cash flow still has to be given before a row can go in.
     *
     * <p>Kept on the session because it is decided by RESOLVE and used by PROVISION_CATEGORIES, two
     * steps apart - and <b>nothing carried it between them</b> until Z4 ran end to end and watched
     * {@code provisioning 0 categories} go by while the resolver had just planned several. The payload
     * of PROVISION_CATEGORIES was a hard-coded {@code null}.
     */
    public void recordCategoryPlan(CategoryPlan planned, Instant now) {
        this.categoryPlan = planned == null ? CategoryPlan.empty() : planned;
        this.lastModifiedAt = now;
    }

    public void recordBalanceCheck(BalanceCheck check, Instant now) {
        this.balanceCheck = check;
        this.lastModifiedAt = now;
    }

    public List<DecisionRecord> openDecisions() {
        return decisions.stream().filter(DecisionRecord::isOpen).toList();
    }

    /**
     * The groups still waiting for a category - what the model is asked about.
     *
     * <p>These four read nothing but this session's own lists, and they used to be static helpers in
     * {@code IngestionSaga} taking a session as their only argument. That is the shape of feature
     * envy: a question about the groups answered somewhere other than where the groups live.
     */
    public List<GroupKey> unresolvedGroupKeys() {
        return groups.stream()
                .filter(group -> !group.isResolved())
                .map(group -> new GroupKey(group.groupKey()))
                .toList();
    }

    /** The decisions to write onto the rows: 22 groups become 381 categorised rows. */
    public Map<GroupKey, Resolution> settledGroups() {
        Map<GroupKey, Resolution> settled = new LinkedHashMap<>();
        for (GroupRecord group : groups) {
            if (group.isResolved()) {
                settled.put(new GroupKey(group.groupKey()), group.resolution());
            }
        }
        return settled;
    }

    /**
     * What an undo would have to remove from the cash flow.
     *
     * <p>The typed view of {@link Compensations#importedCashChangeIds()}, which stores plain strings
     * because a Mongo document may not depend on another module's value type.
     */
    public List<CashChangeId> importedCashChangeIds() {
        return compensations.importedCashChangeIds().stream()
                .map(CashChangeId::of)
                .toList();
    }

    /**
     * Which RESOLVE pass is running: one before CLASSIFY has been asked, two after.
     *
     * <p>Read by both sides of the process - the saga asks it to decide whether the model has had its
     * turn, and {@code SagaInstructions} asks it because the pass number is part of the instruction
     * id. Two callers reading the same list was the reason to put it here rather than on either.
     */
    public int resolvePass() {
        boolean classifyWasDispatched = steps.stream()
                .anyMatch(step -> step.step() == IngestionStep.CLASSIFY);
        return classifyWasDispatched ? 2 : 1;
    }
}
