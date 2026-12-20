package com.multi.vidulum.ingestion_conductor.api.saga.apply_resolution;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;

/** The socket staging plugs into for writing group decisions onto rows. */
public interface ApplyResolutionHandler extends SagaInstructionHandler {

    String TOPIC = "ingestion.cmd.apply-resolution";
    String CONTAINER_FACTORY = "ingestionApplyResolutionContainerFactory";

    void onApplyResolution(ApplyResolution instruction);
}
