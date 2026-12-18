package com.multi.vidulum.ingestion_conductor.api.handler;

import com.multi.vidulum.ingestion_conductor.api.command.LearnDecisionsCommand;
import com.multi.vidulum.shared.module.ModuleEventHandler;

/** The socket the category-resolution worker plugs into for remembering. */
public interface LearnDecisionsHandler extends ModuleEventHandler {

    String TOPIC = "ingestion.cmd.learn";
    String CONTAINER_FACTORY = "ingestionLearnContainerFactory";

    void onLearnDecisions(LearnDecisionsCommand command);
}
