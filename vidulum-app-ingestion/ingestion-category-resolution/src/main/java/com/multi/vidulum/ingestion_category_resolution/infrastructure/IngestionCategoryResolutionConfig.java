package com.multi.vidulum.ingestion_category_resolution.infrastructure;

import com.multi.vidulum.ingestion_category_resolution.app.FallbackCategoryResolver;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategoriesHandler;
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
 * This worker's own beans: the resolver, and how it listens.
 *
 * <p>Same arrangement as the other workers - the conductor names the topic and the factory, the module
 * that subscribes configures the subscription, and the factory is unconditional because a missing named
 * factory fails at startup while an unstarted container costs nothing.
 *
 * <p>{@link FallbackCategoryResolver} is a plain class with no state, declared here rather than
 * annotated, so it stays constructible in a test without a context.
 */
@Configuration
public class IngestionCategoryResolutionConfig {

    @Value("${spring.kafka.bootstrap-servers:}")
    private String bootstrapAddress;

    @Bean
    public FallbackCategoryResolver fallbackCategoryResolver() {
        return new FallbackCategoryResolver();
    }

    @Bean
    public ConsumerFactory<String, ResolveCategories> ingestionResolveConsumerFactory() {
        return new DefaultKafkaConsumerFactory<>(
                Map.of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapAddress),
                new StringDeserializer(),
                new JsonDeserializer<>(ResolveCategories.class, false));
    }

    @Bean(name = ResolveCategoriesHandler.CONTAINER_FACTORY)
    public ConcurrentKafkaListenerContainerFactory<String, ResolveCategories>
            ingestionResolveContainerFactory() {
        ConcurrentKafkaListenerContainerFactory<String, ResolveCategories> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(ingestionResolveConsumerFactory());
        return factory;
    }
}
