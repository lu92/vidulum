package com.multi.vidulum.ingestion_cashflow_writer.infrastructure;

import com.multi.vidulum.ingestion_cashflow_writer.app.ProvisionCategoriesService;
import com.multi.vidulum.ingestion_conductor.api.StepReplyPublisher;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategoriesHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * The socket, plugged in.
 *
 * <p>Implements {@link ProvisionCategoriesHandler} and takes its topic and container factory from the
 * interface's constants - the family's rule, because a topic written inline is type-checked nowhere.
 * The {@code @KafkaListener} is inert under the local transport; the dispatcher calls this method
 * directly instead, which is the same path minus the broker.
 *
 * <p>A thin adapter on purpose: everything that could go wrong is in the service, and a component test
 * exercises it without Kafka.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProvisionCategoriesListener implements ProvisionCategoriesHandler {

    private final ProvisionCategoriesService service;
    private final StepReplyPublisher replies;

    @Override
    @KafkaListener(topics = TOPIC, containerFactory = CONTAINER_FACTORY,
            groupId = "ingestion-cashflow-writer",
            autoStartup = SagaInstructionHandler.ACTIVE_ON_KAFKA)
    public void onProvisionCategories(ProvisionCategories instruction) {
        log.debug("provisioning {} categories for session {}",
                instruction.plan() == null ? 0 : instruction.plan().size(), instruction.sessionId());
        replies.publish(service.provision(instruction));
    }
}
