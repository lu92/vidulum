package com.multi.vidulum.ingestion_conductor.infrastructure;

import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.saga.KafkaStepDispatcher;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The topics of the family, and the conductor's own two halves of the transport.
 *
 * <p>Three things live here and nothing else: the thirteen topics, the producer the dispatcher and the
 * reply publisher share, and the consumer for the one topic <b>this</b> module reads. The twelve
 * instruction consumers are not here on purpose - see below.
 *
 * <h2>Why the topics must exist as beans</h2>
 *
 * <p>The broker runs with {@code KAFKA_AUTO_CREATE_TOPICS_ENABLE: 'false'}, so a topic with no
 * {@code NewTopic} bean is simply absent, and the first symptom is a producer timing out against it.
 * {@code KafkaAdmin} in shared-kernel creates every {@code NewTopic} bean in the application, which is
 * the whole reason declaring them is enough.
 *
 * <p>They are built by walking {@link IngestionStep} and asking
 * {@link KafkaStepDispatcher#topicOf}, not by retyping thirteen strings. A thirteenth dispatched step
 * therefore gets its topic from the same place it gets its route, and cannot get one without the
 * other.
 *
 * <h2>Why the instruction consumers are in the workers</h2>
 *
 * <p>A container factory carries the {@code groupId}'s companions - concurrency, acknowledgement,
 * error handling - and names the type the topic carries. All of that belongs to whoever subscribes,
 * which is why each worker declares its own, exactly as the listener already declares its own
 * {@code groupId}. The conductor keeping them would also be the one edge the {@code ObjectProvider}
 * wiring exists to avoid, and would not survive the workers shipping as separate images.
 *
 * <h2>One partition, and the key that makes more of them safe</h2>
 *
 * <p>Every topic in this repository has one partition, and these start the same way. The
 * {@code sessionId} key is not decoration even so: it is what lets the count be raised later without
 * a session's instructions arriving out of order, because a partition preserves order within itself
 * and two sessions have no order between them worth preserving.
 */
@Configuration
public class IngestionKafkaConfig {

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapAddress;

    @Value("${vidulum.ingestion.step.partitions:1}")
    private int partitions;

    @Value("${vidulum.ingestion.step.replicas:1}")
    private short replicas;

    /**
     * Twelve instruction topics and the one reply topic, in one bean.
     *
     * <p><b>{@link KafkaAdmin.NewTopics}, not {@code List<NewTopic>}.</b> {@code KafkaAdmin} collects
     * beans assignable to {@code NewTopic} or to this wrapper; a {@code List<NewTopic>} matches
     * neither and would be <b>silently ignored</b> - thirteen topics that never get created, and a
     * producer timing out as the first symptom. Checked against the jar rather than assumed, because
     * this is the exact failure shared-kernel's {@code KafkaAdminConfig} already warns about.
     *
     * <p>One bean rather than thirteen methods: the list is walked from {@link IngestionStep}, so a
     * thirteenth dispatched step gets its topic from the same place it gets its route.
     */
    @Bean
    public KafkaAdmin.NewTopics ingestionTopics() {
        return new KafkaAdmin.NewTopics(topics().toArray(NewTopic[]::new));
    }

    /** Also readable by a test, which is how "every dispatched step has a topic" stays true. */
    List<NewTopic> topics() {
        List<NewTopic> topics = Arrays.stream(IngestionStep.values())
                .filter(IngestionStep::isDispatched)
                .map(KafkaStepDispatcher::topicOf)
                .map(topic -> new NewTopic(topic, partitions, replicas))
                .collect(Collectors.toCollection(ArrayList::new));
        topics.add(new NewTopic(StepReply.TOPIC, partitions, replicas));
        return topics;
    }

    /**
     * One producer for both directions.
     *
     * <p>Type headers are off: each topic carries exactly one type, the consumer names it, and leaving
     * {@code __TypeId__} on would make a worker's deserialiser depend on the producer's package names
     * being trusted - a coupling across a text boundary that buys nothing here.
     */
    @Bean
    public ProducerFactory<String, Object> ingestionStepProducerFactory() {
        return new DefaultKafkaProducerFactory<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapAddress,
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class,
                JsonSerializer.ADD_TYPE_INFO_HEADERS, false));
    }

    /** Named, because an application with several modules has several templates. */
    @Bean
    public KafkaTemplate<String, Object> ingestionStepKafkaTemplate() {
        return new KafkaTemplate<>(ingestionStepProducerFactory());
    }

    @Bean
    public ConsumerFactory<String, StepReply> ingestionStepReplyConsumerFactory() {
        return new DefaultKafkaConsumerFactory<>(
                Map.of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapAddress),
                new StringDeserializer(),
                // The type is named here rather than read from a header - see the producer above.
                new JsonDeserializer<>(StepReply.class, false));
    }

    /** The name comes from {@code StepReplyHandler.CONTAINER_FACTORY}, never from a string. */
    @Bean(name = com.multi.vidulum.ingestion_conductor.api.saga.StepReplyHandler.CONTAINER_FACTORY)
    public ConcurrentKafkaListenerContainerFactory<String, StepReply> ingestionReplyContainerFactory() {
        ConcurrentKafkaListenerContainerFactory<String, StepReply> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(ingestionStepReplyConsumerFactory());
        return factory;
    }
}
