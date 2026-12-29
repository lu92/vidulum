package com.multi.vidulum.ingestion_conductor.infrastructure;

import com.multi.vidulum.ingestion_conductor.domain.AutonomyPolicy;
import com.multi.vidulum.ingestion_conductor.saga.StepFailurePolicy;
import com.multi.vidulum.ingestion_conductor.saga.IngestionSaga;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Task K13: the catalogue and the code agree on every default, and a test is what keeps them agreeing.
 *
 * <p><b>Why a test rather than a dependency.</b> {@code AutonomyPolicy} lives in the domain and
 * {@code IngestionProperties} in infrastructure, so the policy cannot read the properties without
 * inverting the one direction this family is built on. The numbers are therefore stated twice on
 * purpose - and the duplication is made safe the way this repository already makes another one safe:
 * {@code TransactionClassificationVocabularyTest} does exactly this for a vocabulary shared across a
 * text boundary. Duplication across a boundary needs a test, not a module.
 *
 * <p><b>What it would catch.</b> Somebody raising {@code DEFAULT_MAX_ATTEMPTS} to 5 in the saga and
 * leaving the key at 3: the application would then retry three times while every document, every design
 * note and every operator's mental model said five. That is the failure this file exists for, and it is
 * silent in production - a retry count does not announce itself.
 */
@DisplayName("K13: every documented default is the value the code actually uses")
class IngestionPropertiesDefaultsTest {

    /** Bound with nothing configured, which is what a deployment that sets no key gets. */
    private static final IngestionProperties DEFAULTS = bindWithNothingConfigured();

    @Test
    @DisplayName("The saga's retry and deadline constants are the documented keys")
    void shouldMatchTheSagasOwnConstants() {
        assertThat(DEFAULTS.step().maxAttempts()).isEqualTo(StepFailurePolicy.DEFAULT_MAX_ATTEMPTS);
        assertThat(DEFAULTS.step().timeout()).isEqualTo(StepFailurePolicy.DEFAULT_STEP_TIMEOUT);
    }

    /**
     * The five numbers {@code AutonomyPolicy.recommended()} carries as literals.
     *
     * <p>Asserted component by component rather than by comparing whole objects, because the policy also
     * carries a level and a fallback - choices, not thresholds - which have no business being in a
     * properties file.
     */
    @Test
    @DisplayName("The recommended policy's thresholds are the documented keys")
    void shouldMatchTheRecommendedPolicysThresholds() {
        AutonomyPolicy recommended = AutonomyPolicy.recommended();
        IngestionProperties.Policy configured = DEFAULTS.policy();

        assertThat(configured.autoAcceptConfidence()).isEqualTo(recommended.autoAcceptConfidence());
        assertThat(configured.askConfidenceFloor()).isEqualTo(recommended.askConfidenceFloor());
        assertThat(configured.askOnlyTopShareOfValue()).isEqualTo(recommended.askOnlyTopShareOfValue());
        assertThat(configured.maxQuestions())
                .as("seven is the number the whole design is measured against")
                .isEqualTo(recommended.maxQuestions());
        assertThat(configured.decisionTtl()).isEqualTo(recommended.decisionTtl());
    }

    /**
     * AUTOPILOT differs from the recommended policy in exactly one number, and that is the design.
     *
     * <p>Asserting it here keeps the catalogue honest about what a mode is: not a second set of
     * thresholds, but the same ones with the questions turned off.
     */
    @Test
    @DisplayName("Autopilot is the recommended policy with the questions turned off, nothing else")
    void shouldDifferFromAutopilotOnlyInTheNumberOfQuestions() {
        AutonomyPolicy recommended = AutonomyPolicy.recommended();
        AutonomyPolicy autopilot = AutonomyPolicy.autopilot();

        assertThat(autopilot.maxQuestions()).isZero();
        assertThat(autopilot)
                .usingRecursiveComparison()
                .ignoringFields("level", "maxQuestions")
                .isEqualTo(recommended);
    }

    @Test
    @DisplayName("A key the catalogue names is a key something can actually set")
    void shouldBindEveryKeyFromConfiguration() {
        IngestionProperties configured = bind(Map.of(
                "vidulum.ingestion.step.transport", "kafka",
                "vidulum.ingestion.step.max-attempts", "9",
                "vidulum.ingestion.step.timeout", "PT30S",
                "vidulum.ingestion.rows.ttl", "PT1H",
                "vidulum.ingestion.session.rollback-window", "PT15M",
                "vidulum.ingestion.policy.max-questions", "3"));

        assertThat(configured.step().transport()).isEqualTo("kafka");
        assertThat(configured.step().maxAttempts()).isEqualTo(9);
        assertThat(configured.step().timeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(configured.rows().ttl()).isEqualTo(Duration.ofHours(1));
        assertThat(configured.session().rollbackWindow()).isEqualTo(Duration.ofMinutes(15));
        assertThat(configured.policy().maxQuestions()).isEqualTo(3);

        assertThat(configured.step().partitions())
                .as("a key left alone keeps its default rather than becoming zero")
                .isEqualTo(1);
    }

    /**
     * The transport default is the one key whose wrong value is a measured outage in this repository.
     *
     * <p>An HTTP adapter with {@code matchIfMissing = true} on a property nothing set made the
     * application create categories by calling its own REST endpoints over loopback, once per category,
     * inside one JVM. Default to the local path; opt in to the broker.
     */
    @Test
    @DisplayName("Nothing configured means in-process, not kafka")
    void shouldDefaultToTheLocalTransport() {
        assertThat(DEFAULTS.step().transport()).isEqualTo("in-process");
    }

    private static IngestionProperties bindWithNothingConfigured() {
        return bind(Map.of());
    }

    private static IngestionProperties bind(Map<String, String> properties) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", Map.copyOf(properties)));
        return Binder.get(environment)
                .bind("vidulum.ingestion", IngestionProperties.class)
                .orElseGet(() -> Binder.get(new StandardEnvironment())
                        .bindOrCreate("vidulum.ingestion", IngestionProperties.class));
    }
}
