package com.multi.vidulum.cashflow.api;

import com.multi.vidulum.cashflow.api.error.CashFlowNotFoundException;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.shared.module.ModuleApi;

import java.util.List;

/**
 * Transactions somebody expects to happen, recorded and withdrawn in batches.
 *
 * <p>One consumer: {@code vidulum-recurring-rules}, across three classes. <b>No ingestion module
 * touches any of this</b>, today or anywhere in the conductor design - which is why it is a separate
 * interface rather than three more methods an importer has to refuse.
 *
 * <p>Grouped by <b>subject</b> rather than by read or write: {@link #countCashChangesByStatus} asks
 * a question and the other two change things, but all three are about what one rule put into a cash
 * flow, and a consumer that appends also needs to count before withdrawing.
 */
public interface CashFlowExpectedChangesModuleApi extends ModuleApi {

    /**
     * Records transactions a consumer expects to happen, all of them or none, and answers with the
     * ids they were given - in the order they were handed over.
     *
     * <p><b>Batch only, on purpose.</b> The single-append endpoint exists for a person adding one
     * planned transaction in the UI; this contract serves a machine deriving many at once, and for
     * such a caller one-at-a-time was never the right shape. A daily recurring rule covers 365 days
     * of the forecast window, and the loop it replaces paid, per occurrence, a request, an aggregate
     * load, a whole-document save, a round trip to the id sequence and a message on the topic.
     *
     * <p><b>Atomic.</b> Every item is checked before any is appended, so a batch either lands whole
     * or changes nothing. This matters more than the cost: a loop that failed on occurrence 200 left
     * 199 cash changes in the cash flow while the caller recorded none of their ids, so nothing could
     * ever find them again.
     *
     * <p>{@code sourceRuleId} ties the batch to whatever derived it, which is how it can later be
     * withdrawn as a batch too.
     *
     * @param changes the transactions to record; empty appends nothing and answers empty
     * @return the ids minted, positionally matching {@code changes}
     * @throws CashFlowNotFoundException when no such cash flow exists
     */
    List<CashChangeId> appendExpected(CashFlowId cashFlowId, String sourceRuleId, List<ExpectedCashChange> changes);

    /**
     * Withdraws expected cash changes a consumer had recorded, by id, in one atomic operation.
     *
     * <p>The counterpart of {@link #appendExpected}, and the pair is the point: whatever derived a
     * batch can take it back, which is how a recurring rule gets edited or deleted without leaving
     * its old predictions in someone's forecast.
     *
     * <p><b>Skips rather than refuses, unlike appendExpected.</b> A cash change that is no longer
     * pending has been confirmed by the owner, so it is a fact about their money and not a
     * prediction any more; removing it would be destroying data the consumer does not own. It is
     * counted in {@link DeletedExpectedCashChanges#skipped()} and left where it is. An id that does
     * not exist is skipped for the same reason - there is nothing to destroy and nothing to report.
     *
     * @param cashChangeIds the ids to withdraw; empty withdraws nothing and answers two zeros
     * @throws CashFlowNotFoundException when no such cash flow exists
     */
    DeletedExpectedCashChanges deleteExpected(CashFlowId cashFlowId, String sourceRuleId, List<CashChangeId> cashChangeIds);

    /**
     * What state the cash changes attributed to {@code sourceRuleId} are in - the dry run of
     * {@link #deleteExpected}, for a consumer that wants to tell someone what deleting would cost
     * before doing it.
     *
     * <p><b>Keyed by {@code sourceRuleId}, not by ids</b>, and that is deliberate: it answers for
     * everything the cash flow attributes to that rule, including anything the rule itself has
     * forgotten. Those two sets can differ, and when they do the difference is the interesting part.
     *
     * <p><b>Cash changes, not expected cash changes</b> - unlike {@link #appendExpected} and
     * {@link #deleteExpected} either side of it. Those two deal only in predictions; this counts all
     * four states a cash change can be in, and a confirmed one has stopped being expected. Naming it
     * after the expected ones would make the number it answers with a contradiction.
     *
     * @return counts only. Which cash change is in which state is cashflow's business; a consumer
     *         asking this question wants a number, and handing back a map invites it to re-derive
     *         the counts from a shape it would have to keep in step.
     * @throws CashFlowNotFoundException when no such cash flow exists
     */
    CashChangeCountsByStatus countCashChangesByStatus(CashFlowId cashFlowId, String sourceRuleId);
}
