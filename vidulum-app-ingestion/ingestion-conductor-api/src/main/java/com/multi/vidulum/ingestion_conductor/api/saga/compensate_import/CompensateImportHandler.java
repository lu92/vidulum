package com.multi.vidulum.ingestion_conductor.api.saga.compensate_import;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;

/** The socket the cash-flow writer plugs into for undoing an import. */
public interface CompensateImportHandler extends SagaInstructionHandler {

    String TOPIC = "ingestion.cmd.unimport";
    String CONTAINER_FACTORY = "ingestionUnimportContainerFactory";

    void onCompensateImport(CompensateImport instruction);
}
