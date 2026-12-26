package com.multi.vidulum.ingestion_cashflow_writer.infrastructure;

import com.multi.vidulum.ingestion_cashflow_writer.app.ImportRowsService;
import com.multi.vidulum.ingestion_conductor.api.StepReplyPublisher;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRows;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRowsHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** The socket, plugged in. The progress replies go out from the service as it works. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ImportRowsListener implements ImportRowsHandler {

    private final ImportRowsService service;
    private final StepReplyPublisher replies;

    @Override
    @KafkaListener(topics = TOPIC, containerFactory = CONTAINER_FACTORY,
            groupId = "ingestion-cashflow-writer",
            autoStartup = SagaInstructionHandler.ACTIVE_ON_KAFKA)
    public void onImportRows(ImportRows instruction) {
        log.debug("importing rows of session {} into cash flow {}",
                instruction.sessionId(), instruction.cashFlowId().id());
        replies.publish(service.importRows(instruction));
    }
}
