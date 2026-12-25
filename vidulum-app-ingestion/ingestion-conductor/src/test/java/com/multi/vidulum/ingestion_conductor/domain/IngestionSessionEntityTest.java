package com.multi.vidulum.ingestion_conductor.domain;

import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("A session is the only record of the process, and it keeps its failure")
class IngestionSessionEntityTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    private static final Failure PROVISIONING_FAILED = Failure.permanent(
            ErrorCode.INGESTION_STEP_FAILED, "category 'Rozrywka' could not be created",
            IngestionStep.PROVISION_CATEGORIES);

    /**
     * The test this whole task exists for.
     *
     * <p>In the module being replaced, {@code failImport()} clears {@code importJobId} at exactly the
     * moment of failure - the trail to the cause disappears when somebody would want it most.
     */
    @Test
    void shouldNeverClearFailureOnceRecorded() {
        IngestionSessionEntity session = session();

        session.fail(PROVISIONING_FAILED, NOW);
        assertThat(session.getFailure()).isEqualTo(PROVISIONING_FAILED);
        assertThat(session.getPhase()).isEqualTo(IngestionPhase.FAILED);

        session.compensate(NOW.plusSeconds(60));

        assertThat(session.getPhase()).isEqualTo(IngestionPhase.COMPENSATED);
        assertThat(session.getFailure())
                .withFailMessage("compensating must not cost the knowledge of what went wrong first")
                .isEqualTo(PROVISIONING_FAILED);
        assertThat(session.hasFailed()).isTrue();
    }

    /** The first reason is the reason; a later one does not rewrite how the session got here. */
    @Test
    void shouldKeepTheFirstFailureWhenAnotherArrives() {
        IngestionSessionEntity session = session();
        Failure later = Failure.retryable(ErrorCode.INGESTION_SESSION_EXPIRED, "too late",
                IngestionStep.IMPORT);

        session.fail(PROVISIONING_FAILED, NOW);
        session.fail(later, NOW.plusSeconds(1));

        assertThat(session.getFailure()).isEqualTo(PROVISIONING_FAILED);
    }

    @Test
    void shouldRefuseToFailWithoutAReason() {
        assertThatThrownBy(() -> session().fail(null, NOW))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("without a reason");
    }

    /** Three attempts are three records: the session can say it retried, and how long each took. */
    @Test
    void shouldKeepStepHistoryAcrossRetries() {
        IngestionSessionEntity session = session();

        for (int attempt = 1; attempt <= 3; attempt++) {
            session.beginStep("step-" + attempt, IngestionStep.IMPORT, attempt, "cmd-1", NOW,
                    NOW.plus(Duration.ofMinutes(5)));
            session.finishStep("step-" + attempt, StepStatus.FAILED, "reply-" + attempt,
                    Failure.retryable(ErrorCode.INGESTION_STEP_FAILED, "timeout", IngestionStep.IMPORT),
                    NOW.plusSeconds(attempt * 10L));
        }

        assertThat(session.getSteps()).hasSize(3)
                .extracting(StepRecord::attempt).containsExactly(1, 2, 3);
        assertThat(session.getSteps()).allSatisfy(step ->
                assertThat(step.instructionId())
                        .withFailMessage("a retry reuses the instructionId - that is what makes it a retry")
                        .isEqualTo("cmd-1"));
        assertThat(session.getSteps().getFirst().durationMs()).isEqualTo(10_000L);
    }

    /** RESOLVE runs twice, so the two passes must be two records with different ids. */
    @Test
    void shouldRecordBothResolvePassesSeparately() {
        IngestionSessionEntity session = session();

        session.beginStep("resolve-1", IngestionStep.RESOLVE, 1, "cmd-a", NOW, NOW.plusSeconds(60));
        session.finishStep("resolve-1", StepStatus.SUCCEEDED, "r1", null, NOW.plusSeconds(2));
        session.beginStep("resolve-2", IngestionStep.RESOLVE, 1, "cmd-b", NOW.plusSeconds(3),
                NOW.plusSeconds(63));

        assertThat(session.getSteps()).hasSize(2)
                .extracting(StepRecord::stepId).containsExactly("resolve-1", "resolve-2");
        assertThat(session.currentStep()).hasValueSatisfying(step ->
                assertThat(step.stepId()).isEqualTo("resolve-2"));
    }

    /** A reply for a step that is no longer current must change nothing, not throw. */
    @Test
    void shouldIgnoreAReplyForAnUnknownStep() {
        IngestionSessionEntity session = session();
        session.beginStep("step-1", IngestionStep.IMPORT, 1, "cmd-1", NOW, NOW.plusSeconds(60));

        session.finishStep("step-from-another-life", StepStatus.SUCCEEDED, "r", null, NOW);

        assertThat(session.getSteps()).singleElement()
                .satisfies(step -> assertThat(step.finishedAt()).isNull());
        assertThat(session.isCurrentInstruction("cmd-1")).isTrue();
        assertThat(session.isCurrentInstruction("cmd-2")).isFalse();
    }

    @Test
    void shouldKnowWhenAStepHasGonePastItsDeadline() {
        IngestionSessionEntity session = session();
        session.beginStep("step-1", IngestionStep.IMPORT, 1, "cmd-1", NOW, NOW.plus(Duration.ofMinutes(5)));

        StepRecord step = session.getSteps().getFirst();

        assertThat(step.isOverdue(NOW.plus(Duration.ofMinutes(4)))).isFalse();
        assertThat(step.isOverdue(NOW.plus(Duration.ofMinutes(6)))).isTrue();
    }

    /** Two truths about one process start the moment a terminal phase can be left. */
    @Test
    void shouldRefuseToLeaveATerminalPhase() {
        IngestionSessionEntity session = session();
        session.moveTo(IngestionPhase.IMPORTED, NOW);

        assertThatThrownBy(() -> session.moveTo(IngestionPhase.IMPORTING, NOW))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("IMPORTED");

        assertThatThrownBy(() -> session.expire(NOW))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldAllowMovingToTheSameTerminalPhaseTwice() {
        IngestionSessionEntity session = session();
        session.moveTo(IngestionPhase.IMPORTED, NOW);

        session.moveTo(IngestionPhase.IMPORTED, NOW.plusSeconds(1));

        assertThat(session.getPhase()).isEqualTo(IngestionPhase.IMPORTED);
    }

    /** Assigned, not faked by Mongo deleting the document under the owner's feet. */
    @Test
    void shouldAssignExpiredRatherThanDisappear() {
        IngestionSessionEntity session = session();
        session.moveTo(IngestionPhase.AWAITING_DECISION, NOW);

        session.expire(NOW.plus(Duration.ofHours(25)));

        assertThat(session.getPhase()).isEqualTo(IngestionPhase.EXPIRED);
        assertThat(session.isTerminal()).isTrue();
    }

    @Test
    void shouldRefuseToCompensateTwice() {
        IngestionSessionEntity session = session();
        session.compensate(NOW);

        assertThatThrownBy(() -> session.compensate(NOW.plusSeconds(1)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already compensated");
    }

    /** A loop, so a new phase has to take a side instead of inheriting a default. */
    @ParameterizedTest
    @EnumSource(IngestionPhase.class)
    void shouldKnowWhichPhasesAreEndings(IngestionPhase phase) {
        boolean expected = switch (phase) {
            case IMPORTED, PARTIALLY_IMPORTED, FAILED, COMPENSATED, EXPIRED, ABANDONED -> true;
            case RECEIVED, PARSED, VALIDATED, CLASSIFIED, RESOLVED, AWAITING_DECISION,
                 PROVISIONING_CATEGORIES, IMPORTING -> false;
        };

        assertThat(phase.isTerminal()).isEqualTo(expected);
    }

    @ParameterizedTest
    @EnumSource(IngestionPhase.class)
    void onlyAnImportedPhaseMeansMoneyReachedTheCashFlow(IngestionPhase phase) {
        assertThat(phase.reachedTheCashFlow())
                .isEqualTo(phase == IngestionPhase.IMPORTED || phase == IngestionPhase.PARTIALLY_IMPORTED);
    }

    @Test
    void shouldAccumulateCompensationsWithoutLosingWhatWasThere() {
        IngestionSessionEntity session = session();

        session.recordCompensations(session.getCompensations()
                .withCreatedCategories(List.of("Rozrywka"))
                .withImported(List.of("CC1000000001", "CC1000000002"), NOW.plus(Duration.ofHours(1)))
                .withLearned(List.of("p1"), List.of("m1")), NOW);

        Compensations compensations = session.getCompensations();
        assertThat(compensations.createdCategoryNames()).containsExactly("Rozrywka");
        assertThat(compensations.importedCashChangeIds()).containsExactly("CC1000000001", "CC1000000002");
        assertThat(compensations.learnedPatternIds()).containsExactly("p1");
        assertThat(compensations.createdMappingIds()).containsExactly("m1");
        assertThat(compensations.hasAnythingToUndo()).isTrue();
        assertThat(compensations.windowClosed(NOW.plus(Duration.ofMinutes(30)))).isFalse();
        assertThat(compensations.windowClosed(NOW.plus(Duration.ofHours(2)))).isTrue();
    }

    @Test
    void shouldReportCountersThatAgreeOrDoNot() {
        assertThat(new RowCounters(402, 402, 381, 15, 6, 381, 0, 381, 0).countersAgree()).isTrue();
        assertThat(new RowCounters(402, 402, 381, 15, 7, 0, 0, 0, 0).countersAgree()).isFalse();
    }

    /**
     * There must be exactly one field answering "where is this session" - the whole point of replacing
     * three parallel status enums with one phase.
     */
    @Test
    void shouldExposeOneStatusNotThree() {
        long statusLikeFields = java.util.Arrays.stream(IngestionSessionEntity.class.getDeclaredFields())
                .filter(field -> field.getType().isEnum())
                .count();

        assertThat(statusLikeFields)
                .withFailMessage("a second enum field on the session is a second source of truth")
                .isEqualTo(1);
        assertThat(java.util.Arrays.stream(IngestionSessionEntity.class.getDeclaredFields())
                .filter(field -> field.getType().isEnum())
                .findFirst().orElseThrow().getType()).isEqualTo(IngestionPhase.class);
    }

    private static IngestionSessionEntity session() {
        return IngestionSessionEntity.builder()
                .sessionId("ING-7f3a9c21")
                .cashFlowId("CF10000001")
                .ownerId("U10000001")
                .canonicalCsvSha256("abc123")
                .originalFileName("nestbank-canonical.csv")
                .phase(IngestionPhase.RECEIVED)
                .policy(AutonomyPolicy.recommended())
                .createdAt(NOW)
                .lastModifiedAt(NOW)
                .build();
    }
}
