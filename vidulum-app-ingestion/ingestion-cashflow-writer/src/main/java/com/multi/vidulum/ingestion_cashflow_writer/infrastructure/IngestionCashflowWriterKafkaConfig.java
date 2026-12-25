package com.multi.vidulum.ingestion_cashflow_writer.infrastructure;

import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRows;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRowsHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategoriesHandler;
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
 * The two sockets this worker fills, and how it subscribes to them.
 *
 * <p>Same arrangement as {@code IngestionStagingKafkaConfig} and for the same reasons: the conductor
 * names the topic and the factory, the subscriber configures the subscription, and the beans are
 * unconditional because a missing named factory fails at startup while an unstarted container costs
 * nothing.
 *
 * <p>Two factories rather than one shared by both sockets, because each names the type its topic
 * carries - {@code ProvisionCategories} and {@code ImportRows} are not interchangeable, and a single
 * factory would have to fall back on type headers to tell them apart.
 */
@Configuration
public class IngestionCashflowWriterKafkaConfig {

    @Value("${spring.kafka.bootstrap-servers:}")
    private String bootstrapAddress;

    private Map<String, Object> consumerProperties() {
        return Map.of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapAddress);
    }

    @Bean
    public ConsumerFactory<String, ProvisionCategories> ingestionProvisionCategoriesConsumerFactory() {
        return new DefaultKafkaConsumerFactory<>(consumerProperties(), new StringDeserializer(),
                new JsonDeserializer<>(ProvisionCategories.class, false));
    }

    @Bean(name = ProvisionCategoriesHandler.CONTAINER_FACTORY)
    public ConcurrentKafkaListenerContainerFactory<String, ProvisionCategories>
            ingestionProvisionCategoriesContainerFactory() {
        ConcurrentKafkaListenerContainerFactory<String, ProvisionCategories> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(ingestionProvisionCategoriesConsumerFactory());
        return factory;
    }

    @Bean
    public ConsumerFactory<String, ImportRows> ingestionImportConsumerFactory() {
        return new DefaultKafkaConsumerFactory<>(consumerProperties(), new StringDeserializer(),
                new JsonDeserializer<>(ImportRows.class, false));
    }

    @Bean(name = ImportRowsHandler.CONTAINER_FACTORY)
    public ConcurrentKafkaListenerContainerFactory<String, ImportRows> ingestionImportContainerFactory() {
        ConcurrentKafkaListenerContainerFactory<String, ImportRows> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(ingestionImportConsumerFactory());
        return factory;
    }
}
