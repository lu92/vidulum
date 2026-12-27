package com.multi.vidulum.ingestion_category_resolution.infrastructure;

import com.multi.vidulum.ingestion_category_resolution.app.ResolveCategoriesService;
import com.multi.vidulum.ingestion_conductor.api.StepReplyPublisher;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategoriesHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * The socket, plugged in. Topic and container factory come from the interface, never from a string.
 *
 * <p>The container polls only when the family runs on Kafka. The bean itself exists in both
 * transports, because the in-process dispatcher resolves this socket by type.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ResolveCategoriesListener implements ResolveCategoriesHandler {

    private final ResolveCategoriesService service;
    private final StepReplyPublisher replies;

    @Override
    @KafkaListener(topics = TOPIC, containerFactory = CONTAINER_FACTORY,
            groupId = "ingestion-category-resolution",
            autoStartup = SagaInstructionHandler.ACTIVE_ON_KAFKA)
    public void onResolveCategories(ResolveCategories instruction) {
        log.debug("resolving {} groups of session {} on pass {}",
                instruction.groups().size(), instruction.sessionId(), instruction.pass());
        replies.publish(service.resolve(instruction));
    }
}
