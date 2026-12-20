package com.multi.vidulum.ingestion_conductor.api.saga.forget_learned;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;

/** The socket the category-resolution worker plugs into for forgetting. */
public interface ForgetLearnedHandler extends SagaInstructionHandler {

    String TOPIC = "ingestion.cmd.unlearn";
    String CONTAINER_FACTORY = "ingestionUnlearnContainerFactory";

    void onForgetLearned(ForgetLearned instruction);
}
