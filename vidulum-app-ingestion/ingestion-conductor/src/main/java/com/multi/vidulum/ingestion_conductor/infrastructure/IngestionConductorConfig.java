package com.multi.vidulum.ingestion_conductor.infrastructure;

import com.multi.vidulum.ingestion_conductor.policy.MaterialityFilter;
import com.multi.vidulum.ingestion_conductor.saga.IngestionSaga;
import com.multi.vidulum.ingestion_conductor.saga.StepFailurePolicy;
import com.multi.vidulum.ingestion_intake.CanonicalCsvParser;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The conductor's collaborators that carry no annotations, because they are not allowed to.
 *
 * <p>Two beans, and the reason they are beans here rather than components where they are written is
 * the same for both: <b>their own modules have no Spring on the classpath, on purpose</b>.
 * {@code ingestion-intake} is a leaf whose pom lists exactly two dependencies - canonical and
 * commons-csv - and {@link IngestionSaga} is a pure function the whole family's test speed depends on
 * being constructible without a context. A module that needs a collaborator from a Spring-free leaf
 * constructs it; the leaf does not learn a framework to be useful.
 *
 * <p>This configuration exists because {@code T1} found the gap the hard way: nothing declared
 * {@link CanonicalCsvParser}, so the first real Spring context raised over this family failed on
 * {@code StartIngestionCommandHandler} with "no qualifying bean". The family's own tests never saw it
 * - they build the parser by hand, which is exactly what a component test should do - and
 * {@code vidulum-app} has not wired the family yet ({@code T11}), so there was nowhere else for it to
 * surface. It would have surfaced there instead, one task later.
 */
@Configuration
@EnableConfigurationProperties(IngestionProperties.class)
public class IngestionConductorConfig {

    /**
     * Parsing happens in process, not over a broker.
     *
     * <p>PARSE is the one step with no instruction and no socket: intake is a pure function, and
     * paying a round trip to call one would buy nothing.
     */
    @Bean
    public CanonicalCsvParser canonicalCsvParser() {
        return new CanonicalCsvParser();
    }

    /**
     * The saga, with its three numbers taken from configuration rather than from its own constants.
     *
     * <p><b>This bean is the whole point of K13 and was missing from the first attempt at it.</b> The
     * catalogue existed, the defaults were tested against the code, and not one key did anything -
     * {@code new IngestionSaga()} builds a {@code StepFailurePolicy} from its own defaults, so
     * {@code vidulum.ingestion.step.max-attempts} was a documented name for a value nothing read. A key
     * that cannot change behaviour is a comment with a colon in it.
     */
    @Bean
    public IngestionSaga ingestionSaga(IngestionProperties properties) {
        IngestionProperties.Step step = properties.step();
        return new IngestionSaga(
                new StepFailurePolicy(step.maxAttempts(), step.timeout(),
                        properties.session().rollbackWindow()),
                new MaterialityFilter());
    }
}
