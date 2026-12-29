package com.multi.vidulum.ingestion_conductor.infrastructure;

import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.domain.StepRecord;
import com.multi.vidulum.ingestion_conductor.api.StepStatus;
import com.multi.vidulum.ingestion_conductor.saga.IngestionSaga;
import com.multi.vidulum.ingestion_conductor.saga.StepFailurePolicy;
import com.multi.vidulum.common.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Task K13, the half that the first attempt at it left out: a key that actually changes behaviour.
 *
 * <p>{@code IngestionPropertiesDefaultsTest} proves the catalogue's defaults equal the code's constants,
 * and that is worth having - but it passes just as happily when <b>nothing reads the catalogue at all</b>,
 * which is exactly what was true when K13 was first marked finished. {@code IngestionProperties} was not
 * even a bean, and {@code new IngestionSaga()} built its policy from its own defaults, so
 * {@code vidulum.ingestion.step.max-attempts} was a documented name for a value nobody read.
 *
 * <p>This test raises the context the application raises, sets a key, and asks the saga whether it
 * noticed. <b>A key that cannot change behaviour is a comment with a colon in it</b>, and only a test
 * that goes through the context can tell the two apart.
 */
@DisplayName("K13: a configured key reaches the saga, not just the catalogue")
class ConfiguredSagaTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(IngestionConductorConfig.class);

    @Test
    @DisplayName("Nothing configured gives the documented default")
    void shouldBuildTheSagaWithTheDocumentedDefaultsWhenNothingIsSet() {
        context.run(raised -> {
            IngestionSaga saga = raised.getBean(IngestionSaga.class);

            assertThat(saga.deadlineFor(Instant.EPOCH))
                    .isEqualTo(Instant.EPOCH.plus(StepFailurePolicy.DEFAULT_STEP_TIMEOUT));
            assertThat(saga.rollbackDeadline(Instant.EPOCH))
                    .isEqualTo(Instant.EPOCH.plus(StepFailurePolicy.DEFAULT_ROLLBACK_WINDOW));
        });
    }

    /**
     * The deadline a configured timeout produces, which is what W3's scheduler will act on.
     *
     * <p>Chosen as the assertion because it is observable from outside the saga: {@code maxAttempts}
     * decides a branch and would need a whole reply to exercise, while a deadline is a value the
     * configuration either reached or did not.
     */
    @Test
    @DisplayName("A configured step timeout moves the deadline the saga hands out")
    void shouldTakeTheStepTimeoutFromConfiguration() {
        context.withPropertyValues("vidulum.ingestion.step.timeout=PT30S").run(raised -> {
            IngestionSaga saga = raised.getBean(IngestionSaga.class);

            assertThat(saga.deadlineFor(Instant.EPOCH))
                    .withFailMessage("the saga still uses its own default, so the key reached nothing")
                    .isEqualTo(Instant.EPOCH.plusSeconds(30));
        });
    }

    @Test
    @DisplayName("A configured rollback window moves the deadline compensation is refused after")
    void shouldTakeTheRollbackWindowFromConfiguration() {
        context.withPropertyValues("vidulum.ingestion.session.rollback-window=PT15M").run(raised -> {
            IngestionSaga saga = raised.getBean(IngestionSaga.class);

            assertThat(saga.rollbackDeadline(Instant.EPOCH))
                    .isEqualTo(Instant.EPOCH.plus(Duration.ofMinutes(15)));
        });
    }

    /**
     * The one key whose effect is a branch rather than a value: how many times a failure is retried.
     *
     * <p>Set to one, so the very first retryable failure compensates instead of being tried again. If
     * the key reached nothing, the saga would still have three attempts and answer with a retry.
     */
    @Test
    @DisplayName("A configured attempt limit changes what the saga does with a retryable failure")
    void shouldTakeTheAttemptLimitFromConfiguration() {
        context.withPropertyValues("vidulum.ingestion.step.max-attempts=1").run(raised -> {
            IngestionSaga saga = raised.getBean(IngestionSaga.class);
            StepFailurePolicy configured = policyOf(saga);

            StepRecord firstAttempt = new StepRecord("step-1", IngestionStep.VALIDATE,
                    StepStatus.FAILED, 1, "i-1", "r-1", Instant.EPOCH, Instant.EPOCH, 0L,
                    Instant.EPOCH, retryable());

            assertThat(configured.shouldRetry(retryable(), firstAttempt))
                    .withFailMessage("one attempt was configured, so there is nothing left to retry")
                    .isFalse();
        });
    }

    private static Failure retryable() {
        return new Failure(ErrorCode.INGESTION_SESSION_NOT_FOUND, "broker said no", true,
                IngestionStep.VALIDATE);
    }

    /**
     * Reaches the policy the context built, because the saga deliberately does not expose it.
     *
     * <p>The alternative was a getter that exists only for this test, which is the shape of API that
     * stops being only for a test.
     */
    private static StepFailurePolicy policyOf(IngestionSaga saga) {
        try {
            var field = IngestionSaga.class.getDeclaredField("failurePolicy");
            field.setAccessible(true);
            return (StepFailurePolicy) field.get(saga);
        } catch (ReflectiveOperationException cannotRead) {
            throw new IllegalStateException("IngestionSaga no longer holds a failurePolicy field",
                    cannotRead);
        }
    }
}
