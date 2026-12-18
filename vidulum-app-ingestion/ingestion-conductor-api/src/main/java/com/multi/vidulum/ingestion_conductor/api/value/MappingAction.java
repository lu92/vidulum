package com.multi.vidulum.ingestion_conductor.api.value;

/**
 * What to do with a group.
 *
 * <p>All four values, and all four reachable - unlike the enum this replaces, where the REST path
 * offered three and the fourth was used only internally by {@code accept-ai}. One vocabulary for one
 * decision, whether it came from the model, from memory, or from a person.
 */
public enum MappingAction {
    MAP_TO_EXISTING,
    CREATE_NEW,
    CREATE_SUBCATEGORY,
    MAP_TO_UNCATEGORIZED
}
