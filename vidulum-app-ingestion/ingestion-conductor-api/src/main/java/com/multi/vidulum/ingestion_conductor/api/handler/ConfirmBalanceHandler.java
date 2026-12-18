package com.multi.vidulum.ingestion_conductor.api.handler;

import com.multi.vidulum.ingestion_conductor.api.command.ConfirmBalanceCommand;
import com.multi.vidulum.shared.module.ModuleEventHandler;

/** The socket the cash-flow writer plugs into for the balance check. */
public interface ConfirmBalanceHandler extends ModuleEventHandler {

    String TOPIC = "ingestion.cmd.confirm-balance";
    String CONTAINER_FACTORY = "ingestionConfirmBalanceContainerFactory";

    void onConfirmBalance(ConfirmBalanceCommand command);
}
