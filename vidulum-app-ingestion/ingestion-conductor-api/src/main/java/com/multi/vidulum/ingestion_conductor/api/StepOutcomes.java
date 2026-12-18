package com.multi.vidulum.ingestion_conductor.api;


import java.util.Map;
import java.util.Set;

/**
 * Which outcomes each step may answer with.
 *
 * <p>In production code rather than only in a test, because the saga needs it to reject a reply whose
 * outcome does not belong to the step it claims to come from - and because a test comparing this map
 * against {@code StepOutcome}'s permitted subclasses is then checking two things that have to agree,
 * not restating one of them.
 *
 * <p>{@link IngestionStep#IMPORT} is the only step with two: {@link ImportProgress} travels with
 * {@code PARTIAL} and {@link RowsImported} ends it.
 */
public final class StepOutcomes {

    private static final Map<IngestionStep, Set<Class<? extends StepOutcome>>> BY_STEP = Map.of(
            IngestionStep.VALIDATE, Set.of(RowsValidated.class),
            IngestionStep.RESOLVE, Set.of(CategoriesResolved.class),
            IngestionStep.CLASSIFY, Set.of(GroupsClassified.class),
            IngestionStep.LEARN, Set.of(DecisionsLearned.class),
            IngestionStep.APPLY_RESOLUTION, Set.of(ResolutionApplied.class),
            IngestionStep.PROVISION_CATEGORIES, Set.of(CategoriesProvisioned.class),
            IngestionStep.IMPORT, Set.of(ImportProgress.class, RowsImported.class),
            IngestionStep.MARK_IMPORTED, Set.of(ImportMarked.class),
            IngestionStep.CONFIRM_BALANCE, Set.of(BalanceConfirmed.class),
            IngestionStep.UNIMPORT, Set.of(ImportCompensated.class));

    private static final Map<IngestionStep, Set<Class<? extends StepOutcome>>> REST = Map.of(
            IngestionStep.UNLEARN, Set.of(LearnedForgotten.class),
            IngestionStep.DISCARD_ROWS, Set.of(RowsDiscarded.class),
            // PARSE runs in process and answers nobody - see IngestionStep.
            IngestionStep.PARSE, Set.of());

    /** What {@code step} may answer with; empty for {@link IngestionStep#PARSE}. */
    public static Set<Class<? extends StepOutcome>> of(IngestionStep step) {
        Set<Class<? extends StepOutcome>> declared = BY_STEP.get(step);
        return declared != null ? declared : REST.getOrDefault(step, Set.of());
    }

    /** Whether this outcome is one the step is allowed to produce. */
    public static boolean matches(IngestionStep step, StepOutcome outcome) {
        return outcome != null && of(step).contains(outcome.getClass());
    }

    private StepOutcomes() {
    }
}
