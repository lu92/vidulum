package com.multi.vidulum.ingestion_conductor.api.handler;

import com.multi.vidulum.ingestion_conductor.api.command.ApplyResolutionCommand;
import com.multi.vidulum.shared.module.ModuleEventHandler;

/** The socket staging plugs into for writing group decisions onto rows. */
public interface ApplyResolutionHandler extends ModuleEventHandler {

    String TOPIC = "ingestion.cmd.apply-resolution";
    String CONTAINER_FACTORY = "ingestionApplyResolutionContainerFactory";

    void onApplyResolution(ApplyResolutionCommand command);
}
