package com.multi.vidulum.ingestion_conductor.api.handler;

import com.multi.vidulum.ingestion_conductor.api.command.ValidateRowsCommand;
import com.multi.vidulum.shared.module.ModuleEventHandler;

/**
 * The socket staging plugs into.
 *
 * <p>The topic and the listener factory are the conductor's to name, so they are constants here
 * rather than strings repeated in a worker. The consumer group is deliberately absent: each worker
 * names its own after itself, which is what makes consumer lag readable per module.
 */
public interface ValidateRowsHandler extends ModuleEventHandler {

    String TOPIC = "ingestion.cmd.validate";
    String CONTAINER_FACTORY = "ingestionValidateContainerFactory";

    void onValidateRows(ValidateRowsCommand command);
}
