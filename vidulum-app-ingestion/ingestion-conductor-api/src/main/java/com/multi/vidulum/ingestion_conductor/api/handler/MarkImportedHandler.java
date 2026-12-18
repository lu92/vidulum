package com.multi.vidulum.ingestion_conductor.api.handler;

import com.multi.vidulum.ingestion_conductor.api.command.MarkImportedCommand;
import com.multi.vidulum.shared.module.ModuleEventHandler;

/** The socket staging plugs into for recording what each row became. */
public interface MarkImportedHandler extends ModuleEventHandler {

    String TOPIC = "ingestion.cmd.mark-imported";
    String CONTAINER_FACTORY = "ingestionMarkImportedContainerFactory";

    void onMarkImported(MarkImportedCommand command);
}
