package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.saga.apply_resolution.ApplyResolution;
import com.multi.vidulum.ingestion_conductor.api.saga.classify_groups.ClassifyGroups;
import com.multi.vidulum.ingestion_conductor.api.saga.compensate_import.CompensateImport;
import com.multi.vidulum.ingestion_conductor.api.saga.confirm_balance.ConfirmBalance;
import com.multi.vidulum.ingestion_conductor.api.saga.discard_rows.DiscardRows;
import com.multi.vidulum.ingestion_conductor.api.saga.forget_learned.ForgetLearned;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRows;
import com.multi.vidulum.ingestion_conductor.api.saga.learn_decisions.LearnDecisions;
import com.multi.vidulum.ingestion_conductor.api.saga.mark_imported.MarkImported;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategories;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRows;
import com.multi.vidulum.ingestion_conductor.api.saga.apply_resolution.ApplyResolutionHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.classify_groups.ClassifyGroupsHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.compensate_import.CompensateImportHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.confirm_balance.ConfirmBalanceHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.discard_rows.DiscardRowsHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.forget_learned.ForgetLearnedHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRowsHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.learn_decisions.LearnDecisionsHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.mark_imported.MarkImportedHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategoriesHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategoriesHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRowsHandler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Calls the worker's handler directly, in this thread.
 *
 * <p>The default, and the one every component test uses. It depends on the <b>socket interfaces</b>
 * from the protocol, never on a worker's implementation - the same arrangement that lets the
 * conductor's pom contain no worker at all.
 *
 * <p>Each handler is an {@link ObjectProvider} rather than a constructor argument, because a worker
 * that is not on the classpath is a legitimate state: the family is built one module at a time, and a
 * conductor with no row store yet must still start. A instruction for an absent worker fails loudly
 * instead of vanishing - a dispatch that silently does nothing is the shape of defect this whole
 * design exists to remove.
 */
@Slf4j
public class InProcessStepDispatcher implements StepDispatcher {

    public static final String TRANSPORT = "in-process";

    private final ObjectProvider<ValidateRowsHandler> validate;
    private final ObjectProvider<ResolveCategoriesHandler> resolve;
    private final ObjectProvider<ClassifyGroupsHandler> classify;
    private final ObjectProvider<LearnDecisionsHandler> learn;
    private final ObjectProvider<ApplyResolutionHandler> applyResolution;
    private final ObjectProvider<ProvisionCategoriesHandler> provision;
    private final ObjectProvider<ImportRowsHandler> importRows;
    private final ObjectProvider<MarkImportedHandler> markImported;
    private final ObjectProvider<ConfirmBalanceHandler> confirmBalance;
    private final ObjectProvider<CompensateImportHandler> compensateImport;
    private final ObjectProvider<ForgetLearnedHandler> forgetLearned;
    private final ObjectProvider<DiscardRowsHandler> discardRows;

    public InProcessStepDispatcher(
            ObjectProvider<ValidateRowsHandler> validate,
            ObjectProvider<ResolveCategoriesHandler> resolve,
            ObjectProvider<ClassifyGroupsHandler> classify,
            ObjectProvider<LearnDecisionsHandler> learn,
            ObjectProvider<ApplyResolutionHandler> applyResolution,
            ObjectProvider<ProvisionCategoriesHandler> provision,
            ObjectProvider<ImportRowsHandler> importRows,
            ObjectProvider<MarkImportedHandler> markImported,
            ObjectProvider<ConfirmBalanceHandler> confirmBalance,
            ObjectProvider<CompensateImportHandler> compensateImport,
            ObjectProvider<ForgetLearnedHandler> forgetLearned,
            ObjectProvider<DiscardRowsHandler> discardRows) {
        this.validate = validate;
        this.resolve = resolve;
        this.classify = classify;
        this.learn = learn;
        this.applyResolution = applyResolution;
        this.provision = provision;
        this.importRows = importRows;
        this.markImported = markImported;
        this.confirmBalance = confirmBalance;
        this.compensateImport = compensateImport;
        this.forgetLearned = forgetLearned;
        this.discardRows = discardRows;
    }

    /**
     * An exhaustive switch over the instruction types, so a thirteenth instruction cannot be added without
     * the compiler asking where it goes.
     */
    @Override
    public void dispatch(SagaInstruction instruction) {
        log.debug("dispatching {} for session {} (attempt {})",
                instruction.step(), instruction.sessionId(), instruction.attempt());
        switch (instruction) {
            case ValidateRows validateRows -> handlerOf(validate, instruction)
                    .onValidateRows(validateRows);
            case ResolveCategories resolveCategories -> handlerOf(resolve, instruction)
                    .onResolveCategories(resolveCategories);
            case ClassifyGroups classifyGroups -> handlerOf(classify, instruction)
                    .onClassifyGroups(classifyGroups);
            case LearnDecisions learnDecisions -> handlerOf(learn, instruction)
                    .onLearnDecisions(learnDecisions);
            case ApplyResolution apply -> handlerOf(applyResolution, instruction)
                    .onApplyResolution(apply);
            case ProvisionCategories provisionCategories -> handlerOf(provision, instruction)
                    .onProvisionCategories(provisionCategories);
            case ImportRows importCommand -> handlerOf(importRows, instruction)
                    .onImportRows(importCommand);
            case MarkImported mark -> handlerOf(markImported, instruction).onMarkImported(mark);
            case ConfirmBalance confirm -> handlerOf(confirmBalance, instruction)
                    .onConfirmBalance(confirm);
            case CompensateImport compensate -> handlerOf(compensateImport, instruction)
                    .onCompensateImport(compensate);
            case ForgetLearned forget -> handlerOf(forgetLearned, instruction)
                    .onForgetLearned(forget);
            case DiscardRows discard -> handlerOf(discardRows, instruction).onDiscardRows(discard);
            default -> throw new IllegalStateException(
                    "no in-process route for " + instruction.getClass().getSimpleName()
                            + " - every step instruction needs one");
        }
    }

    @Override
    public String transport() {
        return TRANSPORT;
    }

    private static <H> H handlerOf(ObjectProvider<H> provider, SagaInstruction instruction) {
        H handler = provider.getIfAvailable();
        if (handler == null) {
            throw new IllegalStateException("nothing answers " + instruction.step()
                    + " in this process - the worker is not on the classpath. Session "
                    + instruction.sessionId() + ", instruction " + instruction.instructionId());
        }
        return handler;
    }
}
