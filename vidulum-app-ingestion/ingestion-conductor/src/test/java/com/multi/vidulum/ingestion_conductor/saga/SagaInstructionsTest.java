package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepStatus;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.domain.AutonomyPolicy;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.multi.vidulum.common.Money;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The invariant that the split created, and nothing else.
 *
 * <p>{@code forStep} and {@code rebuildableFromTheSession} are two switches over one enum that must
 * agree. While both lived in {@code IngestionSaga} next to their only caller, disagreement was
 * unlikely; now they can be edited apart from the retry path that reads them, and <b>a disagreement
 * compiles</b> - a step listed as rebuildable whose arm throws surfaces as an
 * {@code IllegalArgumentException} on a retry, which is to say in production, at the worst moment.
 *
 * <p>Everything else about these payloads is already asserted through {@code IngestionSagaTest},
 * which drives the real decisions; duplicating it here would pin the construction instead of the
 * behaviour.
 */
@DisplayName("Building an instruction agrees with the claim that it can be built")
class SagaInstructionsTest {

    private static final String SESSION = "IS10000001";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @ParameterizedTest
    @EnumSource(IngestionStep.class)
    void aStepIsRebuildableExactlyWhenForStepCanBuildIt(IngestionStep step) {
        IngestionSessionEntity session = session();

        if (SagaInstructions.rebuildableFromTheSession(step)) {
            SagaInstruction instruction = SagaInstructions.forStep(session, step, 2);

            assertThat(instruction.step())
                    .withFailMessage("%s builds an instruction for %s", step, instruction.step())
                    .isEqualTo(step);
            assertThat(instruction.attempt()).isEqualTo(2);
            assertThat(instruction.sessionId()).isEqualTo(SESSION);
        } else {
            assertThatThrownBy(() -> SagaInstructions.forStep(session, step, 2))
                    .withFailMessage("%s is not rebuildable, so forStep must refuse it", step)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("cannot be rebuilt from the session");
        }
    }

    /** A retry reuses the instruction id; that is what lets a worker recognise a repeat. */
    @ParameterizedTest
    @EnumSource(value = IngestionStep.class, names = {"CLASSIFY", "IMPORT", "DISCARD_ROWS"})
    void anInstructionIdSurvivesEveryAttemptAndAStepIdDoesNot(IngestionStep step) {
        IngestionSessionEntity session = session();

        SagaInstruction first = SagaInstructions.forStep(session, step, 1);
        SagaInstruction second = SagaInstructions.forStep(session, step, 2);

        assertThat(second.instructionId()).isEqualTo(first.instructionId());
        assertThat(SagaInstructions.stepId(session, step, 1, 2))
                .isNotEqualTo(SagaInstructions.stepId(session, step, 1, 1));
    }

    /**
     * RESOLVE's two occurrences get two ids, and the pass is read from the session.
     *
     * <p>The one step whose id depends on something other than the step name - which is why
     * {@code resolvePass()} had to be answerable by the session rather than by either caller.
     */
    @Test
    void resolveGetsADistinctIdPerPass() {
        IngestionSessionEntity beforeClassify = session();
        String passOne = SagaInstructions.forStep(beforeClassify, IngestionStep.RESOLVE, 1)
                .instructionId();

        IngestionSessionEntity afterClassify = session();
        afterClassify.beginStep("classify", IngestionStep.CLASSIFY, 1, "c", NOW, NOW.plusSeconds(60));
        afterClassify.finishStep("classify", StepStatus.SUCCEEDED, "r", null, NOW);
        String passTwo = SagaInstructions.forStep(afterClassify, IngestionStep.RESOLVE, 1)
                .instructionId();

        assertThat(beforeClassify.resolvePass()).isEqualTo(1);
        assertThat(afterClassify.resolvePass()).isEqualTo(2);
        assertThat(passTwo).isNotEqualTo(passOne);
    }

    /**
     * A session as it looks once it has reached any rebuildable step.
     *
     * <p>The statement balance is set because <b>CONFIRM_BALANCE is only rebuildable on a session that
     * carries one</b> - {@code afterTheMoneyIsIn} dispatches it exactly when
     * {@code statementCarriesBalance()} holds, and {@code ConfirmBalance} refuses a null {@code asOf}.
     * Without it this fixture asserted something no real retry can reach. The first run of this test
     * found that, which is the half of the invariant the predicate alone does not say.
     */
    private static IngestionSessionEntity session() {
        return IngestionSessionEntity.builder()
                .statementBalance(Money.of(76047.25, "PLN"))
                .statementLastOperationDate(LocalDate.parse("2025-12-31"))
                .sessionId(SESSION)
                .cashFlowId("CF10000001")
                .ownerId("U10000001")
                .detectedLanguage("pl")
                .phase(IngestionPhase.VALIDATED)
                .policy(AutonomyPolicy.recommended())
                .createdAt(NOW)
                .lastModifiedAt(NOW)
                .build();
    }
}
