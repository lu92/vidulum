package com.multi.vidulum.ingestion_conductor.api.handler;

import com.multi.vidulum.ingestion_conductor.api.command.ResolveCategoriesCommand;
import com.multi.vidulum.shared.module.ModuleEventHandler;

/** The socket the category-resolution worker plugs into. */
public interface ResolveCategoriesHandler extends ModuleEventHandler {

    String TOPIC = "ingestion.cmd.resolve";
    String CONTAINER_FACTORY = "ingestionResolveContainerFactory";

    void onResolveCategories(ResolveCategoriesCommand command);
}
