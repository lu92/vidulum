package com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;

/** The socket the category-resolution worker plugs into. */
public interface ResolveCategoriesHandler extends SagaInstructionHandler {

    String TOPIC = "ingestion.cmd.resolve";
    String CONTAINER_FACTORY = "ingestionResolveContainerFactory";

    void onResolveCategories(ResolveCategories instruction);
}
