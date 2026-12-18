package com.multi.vidulum.ingestion_conductor.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * What this session created, so that undoing it can be exact rather than wholesale.
 *
 * <p><b>In the same document as the progress, and that is the repair.</b> In the module this replaces
 * the rollback data lives on a second entity with its own lifecycle, so a rollback never touches the
 * session - which then goes on saying COMPLETED over an empty cash flow. Here there is no second
 * document that could disagree.
 *
 * <p>The four lists are separate because the things differ in how reversible they are: cash changes
 * come back while the cash flow is in SETUP; a category the owner has since used is not ours to
 * delete and Uncategorized never is; learned patterns go, because they came from the same decision as
 * the import; mappings stay, because they are knowledge about a bank rather than about this statement.
 *
 * @param rollbackDeadline after which compensation is refused even in SETUP
 */
public record Compensations(List<String> createdCategoryNames,
                            List<String> importedCashChangeIds,
                            List<String> learnedPatternIds,
                            List<String> createdMappingIds,
                            Instant rollbackDeadline) {

    public Compensations {
        createdCategoryNames = createdCategoryNames == null ? List.of() : List.copyOf(createdCategoryNames);
        importedCashChangeIds = importedCashChangeIds == null ? List.of() : List.copyOf(importedCashChangeIds);
        learnedPatternIds = learnedPatternIds == null ? List.of() : List.copyOf(learnedPatternIds);
        createdMappingIds = createdMappingIds == null ? List.of() : List.copyOf(createdMappingIds);
    }

    public static Compensations nothingYet() {
        return new Compensations(List.of(), List.of(), List.of(), List.of(), null);
    }

    public Compensations withImported(List<String> cashChangeIds, Instant rollbackUntil) {
        List<String> grown = new ArrayList<>(importedCashChangeIds);
        grown.addAll(cashChangeIds);
        return new Compensations(createdCategoryNames, grown, learnedPatternIds, createdMappingIds,
                rollbackUntil);
    }

    public Compensations withCreatedCategories(List<String> names) {
        List<String> grown = new ArrayList<>(createdCategoryNames);
        grown.addAll(names);
        return new Compensations(grown, importedCashChangeIds, learnedPatternIds, createdMappingIds,
                rollbackDeadline);
    }

    public Compensations withLearned(List<String> patternIds, List<String> mappingIds) {
        List<String> patterns = new ArrayList<>(learnedPatternIds);
        patterns.addAll(patternIds);
        List<String> mappings = new ArrayList<>(createdMappingIds);
        mappings.addAll(mappingIds);
        return new Compensations(createdCategoryNames, importedCashChangeIds, patterns, mappings,
                rollbackDeadline);
    }

    public boolean hasAnythingToUndo() {
        return !importedCashChangeIds.isEmpty() || !createdCategoryNames.isEmpty()
                || !learnedPatternIds.isEmpty();
    }

    public boolean windowClosed(Instant now) {
        return rollbackDeadline != null && now.isAfter(rollbackDeadline);
    }
}
