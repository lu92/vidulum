package com.multi.vidulum.ingestion_conductor.app;

import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepStatus;
import com.multi.vidulum.ingestion_conductor.domain.AutoResolveReason;
import com.multi.vidulum.ingestion_conductor.domain.AutonomyPolicy;
import com.multi.vidulum.ingestion_conductor.domain.DecisionRecord;
import com.multi.vidulum.ingestion_conductor.domain.GroupRecord;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.ingestion_conductor.domain.StepRecord;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * What the outside sees of an ingestion.
 *
 * <p><b>One response that renders every screen.</b> Each screen is a function of {@code phase} and
 * nothing else - the UI does not derive the phase, does not keep it, and does not guess what comes
 * next, because the phase changes without the owner's involvement too (a decision's TTL, the recovery
 * scheduler). The module this replaces spreads the same information across two entities with two
 * different status enums, and loses the link to the cause at the moment of failure.
 *
 * <p>All-args constructors throughout, no builders: adding a field to a session must stop a test from
 * compiling rather than pass quietly.
 */
public final class IngestionDto {

    private IngestionDto() {
    }

    /**
     * The whole state of one session.
     *
     * @param counters total, valid, duplicate, rejected, imported - the numbers the progress screen
     *                 shows, and {@code total == valid + duplicate + rejected} always
     *
     * <p><b>Per-row rejections are deliberately not here yet.</b> "Six rows were skipped and here is
     * why" is something the success screen needs rather than a detail somebody drills into, but today
     * those rows live in the step's reply, not in the session - so the screen gets them through
     * {@code GET /rows} (task S11). This paragraph used to be an {@code @param rejectedRows} on a
     * component that was never added.
     */
    public record IngestionSessionJson(
            String sessionId,
            String cashFlowId,
            IngestionPhase phase,
            boolean terminal,
            String originalFileName,
            String transformationId,
            String detectedBank,
            Instant createdAt,
            Instant lastModifiedAt,
            AutonomyPolicy policy,
            CountersJson counters,
            List<StepJson> steps,
            List<GroupJson> groups,
            List<DecisionJson> decisions,
            BalanceCheckJson balanceCheck,
            FailureJson failure) {

        public static IngestionSessionJson from(IngestionSessionEntity session) {
            return new IngestionSessionJson(
                    session.getSessionId(),
                    session.getCashFlowId(),
                    session.getPhase(),
                    session.isTerminal(),
                    session.getOriginalFileName(),
                    session.getTransformationId(),
                    session.getDetectedBank(),
                    session.getCreatedAt(),
                    session.getLastModifiedAt(),
                    session.getPolicy(),
                    CountersJson.from(session),
                    session.getSteps().stream().map(StepJson::from).toList(),
                    session.getGroups().stream().map(GroupJson::from).toList(),
                    session.getDecisions().stream().map(DecisionJson::from).toList(),
                    BalanceCheckJson.from(session),
                    FailureJson.from(session));
        }
    }

    /** What a history list needs, and no more - the full state is one request away. */
    public record IngestionSessionSummaryJson(
            String sessionId,
            IngestionPhase phase,
            boolean terminal,
            String originalFileName,
            int totalRows,
            int importedRows,
            Instant createdAt,
            Instant lastModifiedAt) {

        public static IngestionSessionSummaryJson from(IngestionSessionEntity session) {
            return new IngestionSessionSummaryJson(
                    session.getSessionId(),
                    session.getPhase(),
                    session.isTerminal(),
                    session.getOriginalFileName(),
                    session.getCounters() == null ? 0 : session.getCounters().total(),
                    session.getCounters() == null ? 0 : session.getCounters().imported(),
                    session.getCreatedAt(),
                    session.getLastModifiedAt());
        }
    }

    public record CountersJson(int total, int parsed, int valid, int duplicate, int rejected,
                               int resolved, int unresolved, int imported, int failedToImport) {

        static CountersJson from(IngestionSessionEntity session) {
            var counters = session.getCounters();
            return counters == null
                    ? new CountersJson(0, 0, 0, 0, 0, 0, 0, 0, 0)
                    : new CountersJson(counters.total(), counters.parsed(), counters.valid(),
                    counters.duplicate(), counters.rejected(), counters.resolved(),
                    counters.unresolved(), counters.imported(), counters.failedToImport());
        }
    }

    /**
     * One attempt at one step.
     *
     * <p>Every attempt, not one row per step overwritten - which is how the screen can say "retried
     * twice" instead of only "failed".
     */
    public record StepJson(String stepId, IngestionStep step, StepStatus status, int attempt,
                           Instant startedAt, Instant finishedAt, Long durationMs,
                           FailureJson failure) {

        static StepJson from(StepRecord step) {
            return new StepJson(step.stepId(), step.step(), step.status(), step.attempt(),
                    step.startedAt(), step.finishedAt(), step.durationMs(),
                    step.failure() == null ? null
                            : new FailureJson(step.failure().code().name(), step.failure().message(),
                            step.failure().retryable(), step.failure().step()));
        }
    }

    /**
     * A group, with the number that decides whether it was worth a question.
     *
     * @param provisional whether its category was settled by the fallback - the review-later list
     */
    public record GroupJson(String groupKey, int rowCount, double valueShare, List<String> samples,
                            String category, boolean provisional, boolean resolved) {

        static GroupJson from(GroupRecord group) {
            return new GroupJson(group.groupKey(), group.rowCount(), group.valueShare(),
                    group.samples(),
                    group.resolution() == null ? null : group.resolution().category().name(),
                    group.resolution() != null && group.resolution().provisional(),
                    group.isResolved());
        }
    }

    /**
     * One question and what became of it.
     *
     * @param autoResolved why nobody was asked, when nobody was - the honesty the review list is
     *                     built from
     * @param valueCovered this question's share of the statement's value, so the screen can say
     *                     "these seven cover 61%" rather than implying they cover everything
     */
    public record DecisionJson(String decisionId, String groupKey, boolean open,
                               Instant askedAt, Instant autoResolveAt, Instant answeredAt,
                               AutoResolveReason autoResolved, double valueCovered) {

        static DecisionJson from(DecisionRecord decision) {
            return new DecisionJson(decision.decisionId(), decision.groupKey(), decision.isOpen(),
                    decision.askedAt(), decision.autoResolveAt(), decision.answeredAt(),
                    decision.autoResolved(), decision.valueCovered());
        }
    }

    /**
     * Whether the data agrees with the bank.
     *
     * @param asOf the date of the last operation in the file, never today
     */
    public record BalanceCheckJson(String source, LocalDate asOf, String declaredBalance,
                                   String calculatedBalance, String difference,
                                   String adjustmentCashChangeId, boolean agrees) {

        static BalanceCheckJson from(IngestionSessionEntity session) {
            var check = session.getBalanceCheck();
            if (check == null) {
                return null;
            }
            return new BalanceCheckJson(
                    check.source() == null ? null : check.source().name(),
                    check.asOf(),
                    check.declaredBalance() == null ? null : check.declaredBalance().toString(),
                    check.calculatedBalance() == null ? null : check.calculatedBalance().toString(),
                    check.difference() == null ? null : check.difference().toString(),
                    check.adjustmentCashChangeId(),
                    check.agrees());
        }
    }

    /**
     * Why it failed, and it is never cleared.
     *
     * <p>The field whose counterpart in the module being replaced is zeroed at the exact moment of
     * failure, leaving the screen with nothing to show.
     */
    public record FailureJson(String code, String message, boolean retryable, IngestionStep step) {

        static FailureJson from(IngestionSessionEntity session) {
            var failure = session.getFailure();
            return failure == null ? null
                    : new FailureJson(failure.code().name(), failure.message(), failure.retryable(),
                    failure.step());
        }
    }

    /** What a start returns: enough to begin polling, and nothing the caller has to interpret. */
    public record StartedIngestionJson(String sessionId, IngestionPhase phase) {
    }
}
