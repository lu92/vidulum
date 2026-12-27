package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.saga.apply_resolution.ApplyResolution;
import com.multi.vidulum.ingestion_conductor.api.saga.classify_groups.ClassifyGroups;
import com.multi.vidulum.ingestion_conductor.api.saga.compensate_import.CompensateImport;
import com.multi.vidulum.ingestion_conductor.api.saga.confirm_balance.ConfirmBalance;
import com.multi.vidulum.ingestion_conductor.api.saga.discard_rows.DiscardRows;
import com.multi.vidulum.ingestion_conductor.api.saga.forget_learned.ForgetLearned;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRows;
import com.multi.vidulum.ingestion_conductor.api.saga.mark_imported.MarkImported;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRows;
import com.multi.vidulum.ingestion_conductor.api.value.BalanceSource;
import com.multi.vidulum.ingestion_conductor.api.value.CategorySnapshot;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_conductor.api.value.Suggestion;
import com.multi.vidulum.ingestion_conductor.domain.GroupRecord;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;

import java.util.List;

/**
 * What each instruction looks like, and what identifies it.
 *
 * <p>Split out of {@link IngestionSaga} because it answers a different question and changes for a
 * different reason. The saga decides <b>which step comes next</b>; this decides <b>what that step's
 * payload is</b>. Measured rather than felt: the saga held three exhaustive switches over
 * {@link IngestionStep} - what comes next, what the payload is, and whether it can be rebuilt - and
 * two of the three are here. Adding a field to a command now touches this file only.
 *
 * <p>The visible consequence is that {@code IngestionSaga} no longer imports a single one of the
 * twelve instruction records - only {@link SagaInstruction} - so nothing about a payload's shape can
 * leak into the file that holds the order of the process.
 *
 * <h2>Why the ids live here too</h2>
 *
 * <p>An instruction's identity is part of building it: {@link #instructionId} is derived, not stored,
 * and {@link #forStep} needs it for every arm. {@code IngestionSaga} keeps thin public delegates
 * because three callers address the saga by name - the two command handlers writing a
 * {@code StepRecord} and the tests - and renaming their call sites is a separate change (the
 * {@code StepIds} idea in the analysis).
 *
 * <p>Deliberately stateless statics with no collaborator: building a payload reads the session and
 * nothing else. A class with a constructor here would suggest there is something to configure.
 *
 * <p>Public because the booking handler rebuilds an instruction after writing the reply down - see
 * {@code rebuiltFromTheWrittenSession}. It started package-private; the day a second caller appeared was
 * also the day the reason for it became visible, so the widening is recorded rather than quiet.
 */
public final class SagaInstructions {

    private static final int DEFAULT_BATCH_SIZE = 100;
    private static final int DEFAULT_PROGRESS_EVERY = 50;

    private SagaInstructions() {
    }

    // ——————————————————————————————————————————————————— identity

    /** Stable across retries, distinct per occurrence - see the note on {@link IngestionSaga}. */
    public static String instructionId(IngestionSessionEntity session, IngestionStep step, int occurrence) {
        return session.getSessionId() + ":" + step + ":" + occurrence;
    }

    /** New for every attempt, so each one gets its own record. */
    public static String stepId(IngestionSessionEntity session, IngestionStep step, int occurrence,
                         int attempt) {
        return instructionId(session, step, occurrence) + "#" + attempt;
    }

    /** RESOLVE is the only step that occurs twice without it being a retry. */
    private static int occurrenceOf(IngestionSessionEntity session, IngestionStep step) {
        return step == IngestionStep.RESOLVE ? session.resolvePass() : 1;
    }

    // ——————————————————————————————————————————————————— the three that carry what the session does not keep

    /**
     * The first instruction, and the only one carrying the rows themselves.
     *
     * <p>Everything after VALIDATE travels by reference, which is why this one cannot be rebuilt from
     * the session and has to be built where the rows still are.
     */
    public static ValidateRows validateRows(IngestionSessionEntity session, List<CanonicalRow> rows,
                                     OwnedAccounts ownedAccounts) {
        return new ValidateRows(session.getSessionId(),
                instructionId(session, IngestionStep.VALIDATE, 1), 1,
                CashFlowId.of(session.getCashFlowId()), UserId.of(session.getOwnerId()),
                null, null, ownedAccounts, 0, 1, rows);
    }

    /** The pairs come from the IMPORT reply, so this is built where that reply is read. */
    public static MarkImported markImported(IngestionSessionEntity session, List<ImportedPair> pairs) {
        return new MarkImported(session.getSessionId(),
                instructionId(session, IngestionStep.MARK_IMPORTED, 1), 1, pairs);
    }

    /** Only the groups the free ladder could not settle - never the whole statement. */
    public static ClassifyGroups classifyGroups(IngestionSessionEntity session, List<GroupSummary> open) {
        return new ClassifyGroups(session.getSessionId(),
                instructionId(session, IngestionStep.CLASSIFY, 1), 1,
                CashFlowId.of(session.getCashFlowId()), session.getDetectedLanguage(),
                open.stream().map(GroupSummary::key).toList(),
                CategorySnapshot.empty());
    }

    /**
     * One of RESOLVE's two occurrences - the pass number is part of the instruction id, not a retry.
     *
     * <p>Pass one gets no suggestions even if some were given, because pass one <i>is</i> the free
     * ladder; suggestions only exist after CLASSIFY has run.
     */
    public static ResolveCategories resolveCategories(IngestionSessionEntity session, int pass, int attempt,
                                               List<Suggestion> suggestions) {
        return new ResolveCategories(session.getSessionId(),
                instructionId(session, IngestionStep.RESOLVE, pass), attempt,
                CashFlowId.of(session.getCashFlowId()), pass,
                session.getGroups().stream().map(GroupRecord::asSummary).toList(),
                CategorySnapshot.empty(), pass == 1 ? List.of() : suggestions);
    }

    // ——————————————————————————————————————————————————— everything rebuildable from the session

    /**
     * The instruction for a step, at the given attempt.
     *
     * <p><b>One place, used by both the forward path and the retry.</b> It used to be two: each
     * instruction was constructed once with attempt 1 and again in the retry path with the next
     * attempt, differing in nothing else - and two places building one object is the shape of defect
     * this codebase already has a rule about.
     *
     * @throws IllegalArgumentException for the three steps that carry data the session does not keep -
     *                                 callers check {@link #rebuildableFromTheSession} first
     */
    public static SagaInstruction forStep(IngestionSessionEntity session, IngestionStep step, int attempt) {
        String instructionId = instructionId(session, step, occurrenceOf(session, step));
        CashFlowId cashFlowId = CashFlowId.of(session.getCashFlowId());

        return switch (step) {
            case RESOLVE -> resolveCategories(session, session.resolvePass(), attempt, List.of());

            case CLASSIFY -> new ClassifyGroups(session.getSessionId(), instructionId, attempt,
                    cashFlowId, session.getDetectedLanguage(), session.unresolvedGroupKeys(),
                    CategorySnapshot.empty());

            case APPLY_RESOLUTION -> new ApplyResolution(session.getSessionId(), instructionId,
                    attempt, session.settledGroups());

            // The plan comes from the session, which RESOLVE wrote it onto. It was a hard-coded null
            // until Z4 ran: the resolver planned categories, nothing carried them two steps across, and
            // the writer was asked to provision nothing while the import went ahead regardless.
            case PROVISION_CATEGORIES -> new ProvisionCategories(session.getSessionId(),
                    instructionId, attempt, cashFlowId, session.getCategoryPlan());

            case IMPORT -> new ImportRows(session.getSessionId(), instructionId, attempt,
                    cashFlowId, DEFAULT_BATCH_SIZE, DEFAULT_PROGRESS_EVERY);

            // Retried empty on purpose: the pairs belong to the IMPORT reply, and marking a row that is
            // already marked is a no-op, so a resumed step loses nothing.
            case MARK_IMPORTED -> new MarkImported(session.getSessionId(), instructionId, attempt,
                    List.of());

            case CONFIRM_BALANCE -> new ConfirmBalance(session.getSessionId(), instructionId,
                    attempt, cashFlowId, session.getStatementLastOperationDate(),
                    session.getStatementBalance(), BalanceSource.FROM_STATEMENT,
                    // Never without the owner's explicit consent: an adjustment is a real transaction
                    // in their cash flow with no counterpart at the bank.
                    false);

            case UNIMPORT -> new CompensateImport(session.getSessionId(), instructionId, attempt,
                    cashFlowId, session.importedCashChangeIds(), List.of());

            case UNLEARN -> new ForgetLearned(session.getSessionId(), instructionId, attempt,
                    cashFlowId, session.getCompensations().learnedPatternIds(), List.of());

            case DISCARD_ROWS -> new DiscardRows(session.getSessionId(), instructionId, attempt);

            // VALIDATE carries 402 rows and LEARN the owner's answers; neither is on the session, so
            // only the caller that still holds them can build these.
            case VALIDATE, LEARN, PARSE -> throw new IllegalArgumentException(
                    step + " cannot be rebuilt from the session - see rebuildableFromTheSession");
        };
    }

    /**
     * Whether a step's instruction can be rebuilt without the data that produced it.
     *
     * <p>VALIDATE carries the 402 rows and LEARN the owner's answers. PARSE has no instruction at all -
     * intake is a leaf the conductor calls in process.
     *
     * <p>A predicate rather than a {@code null} return, and rather than three subtypes that throw: the
     * asymmetry is real and checking it at the call site keeps it visible. Hiding it behind a handler
     * hierarchy would make three of thirteen refuse a method the others promise.
     */
    public static boolean rebuildableFromTheSession(IngestionStep step) {
        return switch (step) {
            case VALIDATE, LEARN, PARSE -> false;
            case RESOLVE, CLASSIFY, APPLY_RESOLUTION, PROVISION_CATEGORIES, IMPORT, MARK_IMPORTED,
                 CONFIRM_BALANCE, UNIMPORT, UNLEARN, DISCARD_ROWS -> true;
        };
    }
}
