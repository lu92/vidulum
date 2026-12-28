package com.multi.vidulum.cashflow.api;

import com.multi.vidulum.cashflow.api.error.CashFlowNotFoundException;
import com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.shared.module.ModuleApi;

/**
 * The shape of a cash flow, for anybody who has to know it before touching one.
 *
 * <p><b>The most widely needed question in this contract, and the cheapest.</b> Four consumers ask
 * it for four different reasons: the conductor to learn whether a cash flow exists and is open for
 * import, staging to learn which dates it will accept, recurring-rules to check a category, and -
 * once compensation lands - the writer to learn whether a rollback is still allowed. That is why it
 * is on its own interface rather than bundled with the import questions: three of those four have no
 * business asking anything else.
 *
 * @see <a href="file:../../../../../../../docs/features-backlog/ingestion-conductor-design/14-kontrakt-cashflow-kto-co-wola.md">who calls which method, measured</a>
 */
public interface CashFlowSkeletonModuleApi extends ModuleApi {

    /**
     * The skeleton of a cash flow: who owns it, which period it is in, and how it organises money
     * into categories.
     *
     * <p><b>No transactions.</b> A cash flow with four years of history answers this with the same
     * payload as one created a minute ago - which is the whole point, and which
     * {@code CashFlowSkeletonViewComponentTest} asserts rather than trusts.
     *
     * <p><b>It answers existence too.</b> A consumer that only wants to know whether a cash flow is
     * there calls this and lets {@link CashFlowNotFoundException} answer; asking first and fetching
     * second is two calls - over HTTP, two requests - for data the first one already brings back.
     *
     * @throws CashFlowNotFoundException when no such cash flow exists
     */
    CashFlowSkeletonView skeletonOf(CashFlowId cashFlowId);
}
