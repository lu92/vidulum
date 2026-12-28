package com.multi.vidulum.cashflow.api;

import com.multi.vidulum.cashflow.api.error.CashFlowNotFoundException;
import com.multi.vidulum.cashflow.api.error.CategoryAlreadyExistsException;
import com.multi.vidulum.cashflow.api.error.ImportDateBeforeStartPeriodException;
import com.multi.vidulum.cashflow.api.error.ImportDateInFutureException;
import com.multi.vidulum.cashflow.api.error.ImportDateOutsideSetupPeriodException;
import com.multi.vidulum.cashflow.api.error.ImportNotAllowedInClosedModeException;
import com.multi.vidulum.cashflow.api.error.ImportToForecastedMonthNotAllowedException;
import com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.shared.module.ModuleApi;

/**
 * Writing a bank statement into a cash flow - the whole of it, and for one consumer only.
 *
 * <p><b>One module may write to a cash flow: {@code ingestion-cashflow-writer}.</b> The conductor
 * orchestrates and staging judges, but neither puts anything in - and this interface is how that is
 * said in types rather than in a comment. A class in {@code ingestion_staging} or
 * {@code ingestion_conductor} that mentions this type is a boundary violation, which
 * {@code ModuleBoundariesArchTest} is what checks.
 *
 * <p><b>It will grow, and only in one direction.</b> {@code rollbackImport} joins it when the writer
 * gets its compensation handler (W2), {@code confirmBalance} with X9 and {@code deleteImported} with
 * X2 - every planned write in the design lands on the same module. That is the evidence this is a
 * role and not a leftover bucket.
 *
 * @see <a href="file:../../../../../../../docs/features-backlog/ingestion-conductor-design/08-ingestion-cashflow-writer.md">the writer's specification</a>
 */
public interface CashFlowImportModuleApi extends ModuleApi {

    /**
     * Adds a category to a cash flow.
     *
     * <p>The contract's first <b>write</b>, and the reason it is here is that four call sites in
     * bank-data-ingestion were reaching for it through a port they had declared themselves: the
     * import job creating the categories a CSV implies, {@code force-uncategorized} creating
     * {@code Uncategorized} for each direction that needs it, and {@code accept-ai} creating the
     * ones a model proposed.
     *
     * <p><b>{@code parentCategoryName} is nullable, and {@code null} means a top-level category</b>
     * - the same encoding {@link com.multi.vidulum.cashflow.api.view.CategoryNodeView#isRoot()}
     * uses for the same thing, so the two halves of this contract agree on what a root is. The
     * implementation translates it into whatever the domain spells "no parent" as; a caller must
     * not have to know that word, and when this translation was missing the forecast projection
     * died on the event with an NPE while every write still succeeded.
     *
     * <p><b>On {@code isImport}.</b> It says this category is being created as part of importing
     * history, which is the one circumstance under which a cash flow still in
     * {@link com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView.LifecyclePhase#SETUP} accepts
     * a new category at all; a user-initiated creation on a cash flow in SETUP is refused. It is a
     * parameter rather than two methods or a hardcoded default because it is a property of the
     * request, and the alternative is what the code did before: the HTTP client pinned
     * {@code ?isImport=true} into its URL, so the one caller that was <i>not</i> importing got
     * import permissions silently and no call site said which it was. A flag that changes what the
     * aggregate allows should be visible at the call site.
     *
     * @throws CashFlowNotFoundException      when no such cash flow exists
     * @throws CategoryAlreadyExistsException when an active category already holds that name
     */
    void createCategory(CashFlowId cashFlowId,
                        CategoryName categoryName,
                        CategoryName parentCategoryName,
                        Type type,
                        boolean isImport);

    /**
     * Records a transaction that already happened, and answers with the id it was given.
     *
     * <p>The other half of what an import does, after {@link #createCategory} has made the
     * categories a statement implies. One call site: the writer's import step, looping over the rows
     * that passed validation.
     *
     * <p><b>Whether a date will be accepted is answerable before calling this</b>, and cheaply -
     * {@link CashFlowSkeletonView#importWindow()} carries the rule, so a consumer validates a whole
     * statement against one fetched skeleton rather than discovering refusals one write at a time.
     * This method still enforces it, because a contract may not trust a caller to have asked; the
     * window exists so the caller need not fail to find out.
     *
     * <p><b>Idempotent on {@code bankTransactionId}.</b> Calling it twice with the same bank
     * transaction records it once and answers both times with the id it got the first time, which is
     * what makes re-uploading a statement a no-op instead of 402 duplicate transactions. The guard
     * is in the aggregate rather than a unique index, because cash changes are an embedded array and
     * a multikey unique index permits repeats inside one document - so there is no storage-level
     * guarantee behind it, only {@code CashFlow.findImported}.
     *
     * @return the id of the recorded cash change, new or already held
     * @throws CashFlowNotFoundException                 when no such cash flow exists
     * @throws ImportNotAllowedInClosedModeException     when the cash flow is closed
     * @throws ImportDateOutsideSetupPeriodException     in SETUP, when the date is not historical
     * @throws ImportToForecastedMonthNotAllowedException in OPEN, when the date is in a future month
     * @throws ImportDateBeforeStartPeriodException      when the date precedes the cash flow
     * @throws ImportDateInFutureException               when the date has not happened yet
     */
    CashChangeId importHistorical(CashFlowId cashFlowId, HistoricalCashChange change);
}
