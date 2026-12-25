package com.multi.vidulum.ingestion_conductor.api.saga.confirm_balance;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;

/** The socket the cash-flow writer plugs into for the balance check. */
public interface ConfirmBalanceHandler extends SagaInstructionHandler {

    String TOPIC = "ingestion.cmd.confirm-balance";
    String CONTAINER_FACTORY = "ingestionConfirmBalanceContainerFactory";

    void onConfirmBalance(ConfirmBalance instruction);
}
