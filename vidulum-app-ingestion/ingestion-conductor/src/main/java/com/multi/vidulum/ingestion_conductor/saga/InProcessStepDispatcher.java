package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.ingestion_conductor.api.StepCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ApplyResolutionCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ClassifyGroupsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.CompensateImportCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ConfirmBalanceCommand;
import com.multi.vidulum.ingestion_conductor.api.command.DiscardRowsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ForgetLearnedCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ImportRowsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.LearnDecisionsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.MarkImportedCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ProvisionCategoriesCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ResolveCategoriesCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ValidateRowsCommand;
import com.multi.vidulum.ingestion_conductor.api.handler.ApplyResolutionHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ClassifyGroupsHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.CompensateImportHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ConfirmBalanceHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.DiscardRowsHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ForgetLearnedHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ImportRowsHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.LearnDecisionsHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.MarkImportedHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ProvisionCategoriesHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ResolveCategoriesHandler;
import com.multi.vidulum.ingestion_conductor.api.handler.ValidateRowsHandler;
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
 * conductor with no row store yet must still start. A command for an absent worker fails loudly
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
     * An exhaustive switch over the command types, so a thirteenth command cannot be added without
     * the compiler asking where it goes.
     */
    @Override
    public void dispatch(StepCommand command) {
        log.debug("dispatching {} for session {} (attempt {})",
                command.step(), command.sessionId(), command.attempt());
        switch (command) {
            case ValidateRowsCommand validateRows -> handlerOf(validate, command)
                    .onValidateRows(validateRows);
            case ResolveCategoriesCommand resolveCategories -> handlerOf(resolve, command)
                    .onResolveCategories(resolveCategories);
            case ClassifyGroupsCommand classifyGroups -> handlerOf(classify, command)
                    .onClassifyGroups(classifyGroups);
            case LearnDecisionsCommand learnDecisions -> handlerOf(learn, command)
                    .onLearnDecisions(learnDecisions);
            case ApplyResolutionCommand apply -> handlerOf(applyResolution, command)
                    .onApplyResolution(apply);
            case ProvisionCategoriesCommand provisionCategories -> handlerOf(provision, command)
                    .onProvisionCategories(provisionCategories);
            case ImportRowsCommand importCommand -> handlerOf(importRows, command)
                    .onImportRows(importCommand);
            case MarkImportedCommand mark -> handlerOf(markImported, command).onMarkImported(mark);
            case ConfirmBalanceCommand confirm -> handlerOf(confirmBalance, command)
                    .onConfirmBalance(confirm);
            case CompensateImportCommand compensate -> handlerOf(compensateImport, command)
                    .onCompensateImport(compensate);
            case ForgetLearnedCommand forget -> handlerOf(forgetLearned, command)
                    .onForgetLearned(forget);
            case DiscardRowsCommand discard -> handlerOf(discardRows, command).onDiscardRows(discard);
            default -> throw new IllegalStateException(
                    "no in-process route for " + command.getClass().getSimpleName()
                            + " - every step command needs one");
        }
    }

    @Override
    public String transport() {
        return TRANSPORT;
    }

    private static <H> H handlerOf(ObjectProvider<H> provider, StepCommand command) {
        H handler = provider.getIfAvailable();
        if (handler == null) {
            throw new IllegalStateException("nothing answers " + command.step()
                    + " in this process - the worker is not on the classpath. Session "
                    + command.sessionId() + ", command " + command.commandId());
        }
        return handler;
    }
}
