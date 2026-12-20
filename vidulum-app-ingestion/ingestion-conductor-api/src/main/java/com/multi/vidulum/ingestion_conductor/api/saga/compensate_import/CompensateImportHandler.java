package com.multi.vidulum.ingestion_conductor.api.saga.compensate_import;

import com.multi.vidulum.shared.module.ModuleEventHandler;

/** The socket the cash-flow writer plugs into for undoing an import. */
public interface CompensateImportHandler extends ModuleEventHandler {

    String TOPIC = "ingestion.cmd.unimport";
    String CONTAINER_FACTORY = "ingestionUnimportContainerFactory";

    void onCompensateImport(CompensateImport command);
}
