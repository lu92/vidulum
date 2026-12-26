package com.multi.vidulum.ingestion_conductor.infrastructure;

import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.saga.StepReplyHandler;
import com.multi.vidulum.ingestion_conductor.saga.KafkaStepDispatcher;
import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The thirteen topics, asserted as beans of the type {@code KafkaAdmin} actually collects.
 *
 * <p>Why that distinction is the point of this test: the broker runs with
 * {@code KAFKA_AUTO_CREATE_TOPICS_ENABLE: 'false'}, and {@code KafkaAdmin} creates beans assignable to
 * {@code NewTopic} or to {@link KafkaAdmin.NewTopics}. A {@code List<NewTopic>} matches neither and is
 * <b>silently ignored</b> - the topics would simply not exist, and the first symptom would be a
 * producer timing out. The first version of this configuration returned exactly that list; the jar was
 * read rather than the behaviour assumed, which is the only reason it was caught before a broker was
 * involved.
 *
 * <p>Raised on an {@code ApplicationContextRunner}: no broker, no Docker. Constructing producer and
 * consumer factories contacts nothing.
 */
@DisplayName("Every dispatched step has a topic, and the admin can see them")
class IngestionKafkaConfigTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(IngestionKafkaConfig.class)
            .withPropertyValues("spring.kafka.bootstrap-servers=localhost:9092");

    @Test
    void shouldDeclareATopicForEveryDispatchedStepAndOneForReplies() {
        context.run(raised -> {
            // Two assertions, because they prove different things: that the bean is of the type the
            // admin collects, and that its contents are complete. KafkaAdmin.NewTopics keeps its
            // collection package-private, so the contents are read from the configuration itself.
            assertThat(raised).hasSingleBean(KafkaAdmin.NewTopics.class);
            List<String> declared = topicNamesOf(raised);

            List<String> expected = Arrays.stream(IngestionStep.values())
                    .filter(IngestionStep::isDispatched)
                    .map(KafkaStepDispatcher::topicOf)
                    .toList();

            assertThat(declared).containsAll(expected);
            assertThat(declared).contains(StepReply.TOPIC);
            assertThat(declared).hasSize(expected.size() + 1);
        });
    }

    /** Two steps on one topic would mean a worker reading somebody else's instructions and filtering. */
    @Test
    void shouldDeclareNoTopicTwice() {
        context.run(raised ->
                assertThat(topicNamesOf(raised)).doesNotHaveDuplicates());
    }

    /**
     * One partition by default, like every other topic here - and raisable without touching code.
     *
     * <p>The key is what makes raising it safe; see {@code KafkaStepDispatcherTest}.
     */
    @Test
    void shouldTakePartitionsAndReplicasFromConfiguration() {
        context.run(raised -> assertThat(topicsOf(raised))
                .allSatisfy(topic -> {
                    assertThat(topic.numPartitions()).isEqualTo(1);
                    assertThat(topic.replicationFactor()).isEqualTo((short) 1);
                }));

        context.withPropertyValues("vidulum.ingestion.step.partitions=6",
                        "vidulum.ingestion.step.replicas=3")
                .run(raised -> assertThat(topicsOf(raised))
                        .allSatisfy(topic -> {
                            assertThat(topic.numPartitions()).isEqualTo(6);
                            assertThat(topic.replicationFactor()).isEqualTo((short) 3);
                        }));
    }

    /** The listener names this factory by the socket's constant, so the bean must answer to that name. */
    @Test
    void shouldRegisterTheReplyContainerFactoryUnderTheNameTheSocketDeclares() {
        context.run(raised -> {
            assertThat(raised).hasBean(StepReplyHandler.CONTAINER_FACTORY);
            assertThat(raised.getBean(StepReplyHandler.CONTAINER_FACTORY))
                    .isInstanceOf(ConcurrentKafkaListenerContainerFactory.class);
        });
    }

    /** Asked for by name by both the dispatcher and the reply publisher. */
    @Test
    void shouldNameTheTemplateTheWayItsCallersAskForIt() {
        context.run(raised -> assertThat(raised).hasBean("ingestionStepKafkaTemplate"));
        context.run(raised -> assertThat(raised.getBean("ingestionStepKafkaTemplate"))
                .isInstanceOf(KafkaTemplate.class));
    }

    private static List<String> topicNamesOf(org.springframework.context.ApplicationContext raised) {
        return topicsOf(raised).stream().map(NewTopic::name).toList();
    }

    private static List<NewTopic> topicsOf(org.springframework.context.ApplicationContext raised) {
        return raised.getBean(IngestionKafkaConfig.class).topics();
    }
}
