package com.multi.vidulum.ingestion_conductor.api.saga.classify_groups;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;

/**
 * The socket the classifier plugs into - and the only place in this contract that implies a model.
 *
 * <p>Nothing depends on the module implementing it, which is the condition of the classifier being
 * replaceable; the conductor knows this interface and nothing about who answers it.
 */
public interface ClassifyGroupsHandler extends SagaInstructionHandler {

    String TOPIC = "ingestion.cmd.classify";
    String CONTAINER_FACTORY = "ingestionClassifyContainerFactory";

    void onClassifyGroups(ClassifyGroups instruction);
}
