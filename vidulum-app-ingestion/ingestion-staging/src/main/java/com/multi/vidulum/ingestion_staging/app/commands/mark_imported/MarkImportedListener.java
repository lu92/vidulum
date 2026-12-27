package com.multi.vidulum.ingestion_staging.app.commands.mark_imported;

import com.multi.vidulum.ingestion_conductor.api.StepReplyPublisher;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.mark_imported.MarkImported;
import com.multi.vidulum.ingestion_conductor.api.saga.mark_imported.MarkImportedHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * The socket, plugged in. Topic and container factory come from the interface, never from a string.
 *
 * <p>The container polls only when the family runs on Kafka. The bean itself exists in both
 * transports, because the in-process dispatcher resolves this socket by type - which is why the
 * switch is {@code autoStartup} rather than a condition on the class.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MarkImportedListener implements MarkImportedHandler {

    private final MarkImportedService service;
    private final StepReplyPublisher replies;

    @Override
    @KafkaListener(topics = TOPIC, containerFactory = CONTAINER_FACTORY,
            groupId = "ingestion-staging",
            autoStartup = SagaInstructionHandler.ACTIVE_ON_KAFKA)
    public void onMarkImported(MarkImported instruction) {
        replies.publish(service.mark(instruction));
    }
}
