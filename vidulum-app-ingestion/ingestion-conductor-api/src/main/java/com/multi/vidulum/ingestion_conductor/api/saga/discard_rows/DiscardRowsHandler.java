package com.multi.vidulum.ingestion_conductor.api.saga.discard_rows;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;

/** The socket staging plugs into for discarding rows. */
public interface DiscardRowsHandler extends SagaInstructionHandler {

    String TOPIC = "ingestion.cmd.discard-rows";
    String CONTAINER_FACTORY = "ingestionDiscardRowsContainerFactory";

    void onDiscardRows(DiscardRows instruction);
}
