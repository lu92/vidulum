package com.multi.vidulum.cashflow.api;

import com.multi.vidulum.cashflow.api.error.CashFlowNotFoundException;
import com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.shared.module.ModuleApi;

/**
 * What another module may ask of cashflow - all of it, for the consumers that need all of it.
 *
 * <p><b>This is a composite of four narrower contracts, and the narrow ones are what a new consumer
 * should depend on.</b> The measured average is 2.7 methods per consumer against nine on offer,
 * which is why a module that only reads a skeleton used to have to refuse seven writes it has no
 * business calling - 47 lines of {@code UnsupportedOperationException} across six test doubles in
 * three modules. The four:
 *
 * <ul>
 *   <li>{@link CashFlowSkeletonModuleApi} - the shape of a cash flow. Four consumers, cheapest question
 *   <li>{@link CashFlowImportQueryModuleApi} - what has already been imported. {@code ingestion-staging}
 *   <li>{@link CashFlowImportModuleApi} - writing a statement in. {@code ingestion-cashflow-writer} alone
 *   <li>{@link CashFlowExpectedChangesModuleApi} - a rule's expected changes. {@code recurring-rules} alone
 * </ul>
 *
 * <p><b>Two methods stay here rather than joining one of the four, because their only consumer is
 * {@code bank-data-ingestion}</b> - the v1 module the conductor family replaces, which asks six
 * questions at once and is deleted whole in X4. {@link #exists} goes with it, having no other
 * caller; {@link #rollbackImport} moves to {@link CashFlowImportModuleApi} when the writer gets its
 * compensation handler (W2). Parking them here keeps both out of the narrow interfaces, where they
 * would be methods nobody implements for real.
 *
 * <p><b>The transport is not part of this, and that is demonstrated rather than promised.</b>
 * Two implementations answer this interface and exactly one is a bean at a time:
 * {@code CashFlowModuleApiImpl} in-process through the command and query path, and
 * {@code HttpCashFlowModuleApi} over REST against the same endpoints a browser calls - selected by
 * {@code vidulum.cashflow.api.transport}, which defaults to {@code in-process}. Neither appears
 * here, which is why this is a plain interface with no Spring and no {@code @HttpExchange}; see
 * {@code PortfolioModuleApi} for the pattern. Because one bean implements all four, a consumer that
 * narrows its field still gets it injected by type and nothing in the wiring changes.
 *
 * @see <a href="file:../../../../../../../docs/features-backlog/ingestion-conductor-design/14-kontrakt-cashflow-kto-co-wola.md">who calls which method, measured</a>
 * @see <a href="file:../../../../../../../docs/features-backlog/2026-10-16-cashflow-module-boundaries.md">the analysis</a>
 */
public interface CashFlowModuleApi extends CashFlowSkeletonModuleApi, CashFlowImportQueryModuleApi,
        CashFlowImportModuleApi, CashFlowExpectedChangesModuleApi {

    /**
     * Whether there is such a cash flow at all.
     *
     * <p><b>Redundant, and kept only until its last caller goes.</b> Both remaining call sites are
     * {@code if (!exists(id)) throw new CashFlowNotFoundException(id)} - which is exactly what
     * {@link CashFlowSkeletonModuleApi#skeletonOf} does by itself, in one call instead of two. The
     * conductor faced the same question and chose the skeleton. Deleted with X4.
     *
     * <p>They used to ask the HTTP port, where {@code exists} was
     * {@code try { getCashFlowInfo(); return true; } catch { return false; }} - a boolean
     * manufactured from an exception at the cost of two requests and a payload carrying every
     * transaction.
     */
    boolean exists(CashFlowId cashFlowId);

    /**
     * Discards everything an import put into a cash flow, and answers with how much that was.
     *
     * <p>Allowed only while the cash flow is in
     * {@link CashFlowSkeletonView.LifecyclePhase#SETUP} - once the owner has attested the import,
     * the history is theirs and this refuses. {@code Uncategorized} always survives; everything
     * else goes only if {@code deleteCategories} says so, which a caller decides from whether the
     * import created any categories in the first place.
     *
     * <p><b>The return value is the point of this method existing.</b> See {@link RollbackResult}
     * for what the three callers were doing to obtain those two numbers before - one of them
     * fabricating a zero, one subtracting across five requests, one skipping the work entirely.
     *
     * <p><b>Whole-import, not per-session</b>, which is why it cannot serve the continuous import:
     * in OPEN it would take the previous months' data with it. Selective withdrawal is
     * {@code deleteImported} (X2).
     *
     * @throws CashFlowNotFoundException when no such cash flow exists
     */
    RollbackResult rollbackImport(CashFlowId cashFlowId, boolean deleteCategories);
}
