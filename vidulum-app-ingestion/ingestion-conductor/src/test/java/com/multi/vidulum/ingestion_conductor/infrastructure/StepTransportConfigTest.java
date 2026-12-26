package com.multi.vidulum.ingestion_conductor.infrastructure;

import com.multi.vidulum.ingestion_conductor.saga.InProcessStepDispatcher;
import com.multi.vidulum.ingestion_conductor.saga.IngestionSaga;
import com.multi.vidulum.ingestion_conductor.saga.KafkaStepDispatcher;
import com.multi.vidulum.ingestion_conductor.saga.StepDispatcher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * The transport switch, asserted on a real context rather than on annotations.
 *
 * <p>An {@code ApplicationContextRunner} raises the configuration and nothing else - no broker, no
 * Mongo, no Docker - so "exactly one dispatcher is a bean" is checked rather than hoped for. Asserting
 * that an annotation is present would prove nothing: this codebase has already shipped 28 index
 * annotations that created no index.
 */
@DisplayName("Exactly one step transport is a bean, and by default it is the local one")
class StepTransportConfigTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(StepTransportConfig.class, IngestionConductorConfig.class,
                    KafkaTemplateStub.class);

    /**
     * The one that matters.
     *
     * <p>The ingestion port this family replaces had {@code matchIfMissing} on a <b>remote</b>
     * implementation keyed to a property nothing set, so the application created categories by calling
     * its own REST endpoints over loopback inside one JVM - and every integration test turned it off
     * and substituted a double, which is why it survived. Default to the local path; opt in to the
     * remote one.
     */
    @Test
    void shouldWireTheLocalDispatcherWhenNothingIsConfigured() {
        context.run(raised -> {
            assertThat(raised).hasSingleBean(StepDispatcher.class);
            assertThat(raised.getBean(StepDispatcher.class))
                    .isInstanceOf(InProcessStepDispatcher.class);
            assertThat(raised.getBean(StepDispatcher.class).transport())
                    .isEqualTo(InProcessStepDispatcher.TRANSPORT);
        });
    }

    @Test
    void shouldWireKafkaOnlyWhenAskedTo() {
        context.withPropertyValues(StepTransportConfig.TRANSPORT_PROPERTY + "=kafka")
                .run(raised -> {
                    assertThat(raised).hasSingleBean(StepDispatcher.class);
                    assertThat(raised.getBean(StepDispatcher.class))
                            .isInstanceOf(KafkaStepDispatcher.class);
                });
    }

    @Test
    void shouldWireTheLocalOneWhenItIsNamedExplicitly() {
        context.withPropertyValues(StepTransportConfig.TRANSPORT_PROPERTY + "=in-process")
                .run(raised -> assertThat(raised.getBean(StepDispatcher.class))
                        .isInstanceOf(InProcessStepDispatcher.class));
    }

    /**
     * A typo must leave the application without a dispatcher rather than quietly picking one.
     *
     * <p>Failing to start is the honest outcome: a silent fallback to either transport would mean the
     * deployment is not running what its configuration says.
     */
    @Test
    void shouldWireNothingForAnUnknownTransport() {
        context.withPropertyValues(StepTransportConfig.TRANSPORT_PROPERTY + "=carrier-pigeon")
                .run(raised -> assertThat(raised).doesNotHaveBean(StepDispatcher.class));
    }

    /**
     * The saga is wired whichever transport is chosen, because it does not know about transports.
     *
     * <p>Its bean moved to {@link IngestionConductorConfig} when that class was created - both configs
     * are raised here so the assertion keeps meaning what it meant: choosing a transport decides
     * nothing about the decision function.
     */
    @Test
    void shouldAlwaysWireTheSaga() {
        context.run(raised -> assertThat(raised).hasSingleBean(IngestionSaga.class));
        context.withPropertyValues(StepTransportConfig.TRANSPORT_PROPERTY + "=kafka")
                .run(raised -> assertThat(raised).hasSingleBean(IngestionSaga.class));
    }

    /**
     * Named as production names it, because the dispatcher asks for it by name.
     *
     * <p>Not cosmetic: an application with several modules has several {@code KafkaTemplate}s, and
     * {@code <String, Object>} matches any of them by type. A stub called anything else would pass here
     * and leave the real wiring unproven.
     */
    @Configuration
    static class KafkaTemplateStub {

        @Bean(name = "ingestionStepKafkaTemplate")
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, Object> ingestionStepKafkaTemplate() {
            return mock(KafkaTemplate.class);
        }
    }
}
