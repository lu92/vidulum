package com.multi.vidulum.ingestion_conductor.api.saga.mark_imported;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;

/** The socket staging plugs into for recording what each row became. */
public interface MarkImportedHandler extends SagaInstructionHandler {

    String TOPIC = "ingestion.cmd.mark-imported";
    String CONTAINER_FACTORY = "ingestionMarkImportedContainerFactory";

    void onMarkImported(MarkImported instruction);
}
