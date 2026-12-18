package com.multi.vidulum.ingestion_conductor.api;


import java.util.List;

/**
 * What was remembered from the owner's answers.
 *
 * <p>Both lists go into the session's compensations: a learned pattern came from the same decision as
 * the import, so undoing one undoes the other. Mappings are listed too but are normally kept - they
 * are knowledge about a bank, not about this statement.
 */
public record DecisionsLearned(List<String> mappingIds, List<String> patternIds) implements StepOutcome {

    public DecisionsLearned {
        mappingIds = mappingIds == null ? List.of() : List.copyOf(mappingIds);
        patternIds = patternIds == null ? List.of() : List.copyOf(patternIds);
    }
}
