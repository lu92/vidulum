package com.multi.vidulum.ingestion_conductor.domain;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("The autonomy policy is a copy on the session, and it refuses impossible thresholds")
class AutonomyPolicyTest {

    /**
     * REVIEW_MATERIAL until the cash flow contract gains {@code recategorize} (task X1).
     *
     * <p>AUTOPILOT is only honest when a category can be corrected after the import; today the only
     * tool is a full rollback, so defaulting to it would be offering something we cannot deliver.
     */
    @Test
    void shouldRecommendReviewMaterialUntilRecategoriseExists() {
        AutonomyPolicy policy = AutonomyPolicy.recommended();

        assertThat(policy.level()).isEqualTo(AutonomyPolicy.AutonomyLevel.REVIEW_MATERIAL);
        assertThat(policy.maxQuestions()).isEqualTo(7);
        assertThat(policy.askOnlyTopShareOfValue()).isEqualTo(0.90);
        assertThat(policy.decisionTtl()).isEqualTo(Duration.ofHours(24));
        assertThat(policy.importDespiteRejectedRows())
                .withFailMessage("one bad row must not hold back the other 401")
                .isTrue();
        assertThat(policy.asksAnything()).isTrue();
    }

    @Test
    void autopilotNeverStopsToAsk() {
        assertThat(AutonomyPolicy.autopilot().asksAnything()).isFalse();
    }

    /** A question whose best option is a 40% guess costs attention and buys nothing. */
    @Test
    void shouldRefuseAFloorHigherThanTheAcceptanceThreshold() {
        assertThatThrownBy(() -> new AutonomyPolicy(AutonomyPolicy.AutonomyLevel.REVIEW_MATERIAL,
                50, 90, 0.9, 7, Duration.ofHours(24), AutonomyPolicy.Fallback.UNCATEGORIZED, true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot exceed");
    }

    @Test
    void shouldRefuseAShareThatIsNotAShare() {
        assertThatThrownBy(() -> new AutonomyPolicy(AutonomyPolicy.AutonomyLevel.REVIEW_MATERIAL,
                90, 50, 1.5, 7, Duration.ofHours(24), AutonomyPolicy.Fallback.UNCATEGORIZED, true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("share of 1");

        assertThatThrownBy(() -> new AutonomyPolicy(AutonomyPolicy.AutonomyLevel.REVIEW_MATERIAL,
                90, 50, 0.9, -1, Duration.ofHours(24), AutonomyPolicy.Fallback.UNCATEGORIZED, true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("negative");
    }
}
