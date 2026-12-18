package com.multi.vidulum.ingestion_conductor.api.handler;

import com.multi.vidulum.ingestion_conductor.api.command.DiscardRowsCommand;
import com.multi.vidulum.shared.module.ModuleEventHandler;

/** The socket staging plugs into for discarding rows. */
public interface DiscardRowsHandler extends ModuleEventHandler {

    String TOPIC = "ingestion.cmd.discard-rows";
    String CONTAINER_FACTORY = "ingestionDiscardRowsContainerFactory";

    void onDiscardRows(DiscardRowsCommand command);
}
