package com.multi.vidulum.ingestion_staging.app.commands.discard_rows;

import com.multi.vidulum.ingestion_conductor.api.StepReplyPublisher;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.discard_rows.DiscardRows;
import com.multi.vidulum.ingestion_conductor.api.saga.discard_rows.DiscardRowsHandler;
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
public class DiscardRowsListener implements DiscardRowsHandler {

    private final DiscardRowsService service;
    private final StepReplyPublisher replies;

    @Override
    @KafkaListener(topics = TOPIC, containerFactory = CONTAINER_FACTORY,
            groupId = "ingestion-staging",
            autoStartup = SagaInstructionHandler.ACTIVE_ON_KAFKA)
    public void onDiscardRows(DiscardRows instruction) {
        replies.publish(service.discard(instruction));
    }
}
