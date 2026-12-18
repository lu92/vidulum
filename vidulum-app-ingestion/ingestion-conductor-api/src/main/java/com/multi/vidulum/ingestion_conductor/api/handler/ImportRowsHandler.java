package com.multi.vidulum.ingestion_conductor.api.handler;

import com.multi.vidulum.ingestion_conductor.api.command.ImportRowsCommand;
import com.multi.vidulum.shared.module.ModuleEventHandler;

/** The socket the cash-flow writer plugs into for the import itself. */
public interface ImportRowsHandler extends ModuleEventHandler {

    String TOPIC = "ingestion.cmd.import";
    String CONTAINER_FACTORY = "ingestionImportContainerFactory";

    void onImportRows(ImportRowsCommand command);
}
