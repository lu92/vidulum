package com.multi.vidulum.ingestion_conductor.api.saga.forget_learned;

import com.multi.vidulum.shared.module.ModuleEventHandler;

/** The socket the category-resolution worker plugs into for forgetting. */
public interface ForgetLearnedHandler extends ModuleEventHandler {

    String TOPIC = "ingestion.cmd.unlearn";
    String CONTAINER_FACTORY = "ingestionUnlearnContainerFactory";

    void onForgetLearned(ForgetLearned command);
}
