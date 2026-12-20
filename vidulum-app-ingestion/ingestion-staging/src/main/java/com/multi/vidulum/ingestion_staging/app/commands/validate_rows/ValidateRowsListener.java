package com.multi.vidulum.ingestion_staging.app.commands.validate_rows;

import com.multi.vidulum.ingestion_conductor.api.StepReplyPublisher;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRows;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRowsHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * The socket, plugged in. Topic and container factory come from the interface, never from a string.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ValidateRowsListener implements ValidateRowsHandler {

    private final ValidateRowsService service;
    private final StepReplyPublisher replies;

    @Override
    @KafkaListener(topics = TOPIC, containerFactory = CONTAINER_FACTORY,
            groupId = "ingestion-staging")
    public void onValidateRows(ValidateRows instruction) {
        log.debug("validating {} rows of session {}", instruction.rows().size(), instruction.sessionId());
        replies.publish(service.validate(instruction));
    }
}
