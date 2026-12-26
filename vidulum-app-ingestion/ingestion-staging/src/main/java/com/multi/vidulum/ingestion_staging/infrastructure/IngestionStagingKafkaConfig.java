package com.multi.vidulum.ingestion_staging.infrastructure;

import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRows;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRowsHandler;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.support.serializer.JsonDeserializer;

import java.util.Map;

/**
 * How this worker listens, which is this worker's business and nobody else's.
 *
 * <p>The conductor declares the topic and the factory's <i>name</i>; the module that subscribes
 * declares the factory itself, because what a factory carries - the type on the topic, concurrency,
 * acknowledgement, error handling - is the subscriber's concern, exactly like the {@code groupId}
 * already on {@link com.multi.vidulum.ingestion_staging.app.commands.validate_rows.ValidateRowsListener}.
 * It is also what lets this module ship as its own image without the conductor coming along.
 *
 * <p><b>Unconditional on purpose.</b> The factory bean has to exist in both transports even though the
 * container only polls on Kafka: a missing named factory fails at startup whether or not the container
 * ever starts, so the switch is {@code autoStartup} on the listener, not the presence of this bean.
 * Constructing a {@code ConsumerFactory} contacts no broker.
 */
@Configuration
public class IngestionStagingKafkaConfig {

    @Value("${spring.kafka.bootstrap-servers:}")
    private String bootstrapAddress;

    @Bean
    public ConsumerFactory<String, ValidateRows> ingestionValidateConsumerFactory() {
        return new DefaultKafkaConsumerFactory<>(
                Map.of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapAddress),
                new StringDeserializer(),
                // The type is named here, not read from a __TypeId__ header: one topic, one type, and no
                // dependency on the producer's package names being trusted.
                new JsonDeserializer<>(ValidateRows.class, false));
    }

    @Bean(name = ValidateRowsHandler.CONTAINER_FACTORY)
    public ConcurrentKafkaListenerContainerFactory<String, ValidateRows> ingestionValidateContainerFactory() {
        ConcurrentKafkaListenerContainerFactory<String, ValidateRows> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(ingestionValidateConsumerFactory());
        return factory;
    }
}
