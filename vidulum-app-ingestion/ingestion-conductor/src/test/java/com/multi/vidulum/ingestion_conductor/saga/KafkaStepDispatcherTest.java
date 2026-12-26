package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Two promises of the Kafka transport, checked without a broker.
 *
 * <p><b>Every record is keyed by {@code sessionId}</b>, which is the whole ordering guarantee: a
 * partition preserves order within itself, so one session's instructions cannot overtake each other
 * however many partitions a topic grows to. Every topic in this repository has one partition today,
 * which is exactly why this has to be asserted rather than observed - with one partition a missing key
 * changes nothing, and the day the count is raised it would change everything, silently and only for
 * sessions unlucky enough to span a rebalance.
 *
 * <p><b>Every topic comes off the socket</b>, never from a string here. Before this pattern existed in
 * the codebase a consumer wrote {@code topics = "order_filled"} by hand: the event class was
 * type-checked and the subscription was not.
 */
@DisplayName("Every instruction goes to its own topic, keyed by session")
class KafkaStepDispatcherTest {

    private static final String SESSION = "IS10000001";

    private final List<Sent> sent = new ArrayList<>();
    private final StepDispatcher dispatcher = new KafkaStepDispatcher(capturingTemplate());

    @ParameterizedTest(name = "{0}")
    @MethodSource("com.multi.vidulum.ingestion_conductor.saga.InProcessStepDispatcherTest#everyCommand")
    void shouldKeyEveryRecordBySessionAndSendItToTheStepTopic(IngestionStep step,
                                                              SagaInstruction instruction) {
        dispatcher.dispatch(instruction);

        assertThat(sent).singleElement().satisfies(record -> {
            assertThat(record.key())
                    .withFailMessage("%s was keyed '%s' instead of its own session '%s' - ordering "
                            + "within a session is the one thing the key buys",
                            step, record.key(), instruction.sessionId())
                    .isEqualTo(instruction.sessionId());
            assertThat(record.topic()).isEqualTo(KafkaStepDispatcher.topicOf(step));
            assertThat(record.value()).isSameAs(instruction);
        });
    }

    /** The topic naming convention, asserted on the dispatcher's own map rather than on the sockets. */
    @Test
    void shouldRouteEveryDispatchedStepAndNothingElse() {
        for (IngestionStep step : IngestionStep.values()) {
            if (step.isDispatched()) {
                assertThat(KafkaStepDispatcher.topicOf(step))
                        .withFailMessage("%s is dispatched and has no topic", step)
                        .startsWith("ingestion.cmd.");
            } else {
                assertThat(KafkaStepDispatcher.topicOf(step))
                        .withFailMessage("%s runs in process and must have no topic", step)
                        .isNull();
            }
        }
    }

    /**
     * PARSE must fail loudly rather than publish nowhere.
     *
     * <p>It is unreachable through the saga, which never builds an instruction for it - so this is the
     * guard for the day somebody adds a step to the enum and not to the map.
     */
    @Test
    void shouldRefuseAStepWithNoTopic() {
        assertThatThrownBy(() -> dispatcher.dispatch(new SagaInstruction() {
            public String sessionId() {
                return SESSION;
            }

            public String instructionId() {
                return "i";
            }

            public int attempt() {
                return 1;
            }

            public IngestionStep step() {
                return IngestionStep.PARSE;
            }
        }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no topic for PARSE");
        assertThat(sent).isEmpty();
    }

    @Test
    void shouldReportItsTransport() {
        assertThat(dispatcher.transport()).isEqualTo(KafkaStepDispatcher.TRANSPORT);
    }

    /**
     * A real {@code KafkaTemplate} with its send captured - no broker, no mock framework.
     *
     * <p>Constructing the producer factory contacts nothing; only an actual send would, and that is the
     * method being overridden.
     */
    private KafkaTemplate<String, Object> capturingTemplate() {
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(Map.of())) {
            @Override
            public CompletableFuture<org.springframework.kafka.support.SendResult<String, Object>> send(
                    String topic, String key, Object data) {
                sent.add(new Sent(topic, key, data));
                return CompletableFuture.completedFuture(null);
            }
        };
    }

    private record Sent(String topic, String key, Object value) {
    }
}
