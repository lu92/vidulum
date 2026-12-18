package com.multi.vidulum.ingestion_conductor.api;

import com.multi.vidulum.ingestion_conductor.api.value.Suggestion;

import java.util.List;

/**
 * What the model said about the groups the free ladder could not settle.
 *
 * @param groupsAsked how many went to the model - with the free pass first, this is the number that
 *                    says what the model was actually needed for
 */
public record GroupsClassified(List<Suggestion> suggestions, int groupsAsked) implements StepOutcome {

    public GroupsClassified {
        suggestions = suggestions == null ? List.of() : List.copyOf(suggestions);
    }
}
