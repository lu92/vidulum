package com.multi.vidulum.ingestion_conductor.api.saga.provision_categories;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;

/**
 * The socket the cash-flow writer plugs into.
 *
 * <p>Only that module implements it, and only that module calls {@code createCategory} - a rule
 * checked at the level of method calls, because today three sections call it, each with its own catch.
 */
public interface ProvisionCategoriesHandler extends SagaInstructionHandler {

    String TOPIC = "ingestion.cmd.provision-categories";
    String CONTAINER_FACTORY = "ingestionProvisionCategoriesContainerFactory";

    void onProvisionCategories(ProvisionCategories instruction);
}
