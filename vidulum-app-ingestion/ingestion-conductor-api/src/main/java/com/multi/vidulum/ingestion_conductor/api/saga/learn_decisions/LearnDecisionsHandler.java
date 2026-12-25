package com.multi.vidulum.ingestion_conductor.api.saga.learn_decisions;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;

/** The socket the category-resolution worker plugs into for remembering. */
public interface LearnDecisionsHandler extends SagaInstructionHandler {

    String TOPIC = "ingestion.cmd.learn";
    String CONTAINER_FACTORY = "ingestionLearnContainerFactory";

    void onLearnDecisions(LearnDecisions instruction);
}
