package com.multi.vidulum.cashflow.api;

import com.multi.vidulum.cashflow.api.error.CashFlowNotFoundException;
import com.multi.vidulum.cashflow.api.view.ImportedTransactions;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.shared.module.ModuleApi;

/**
 * What a cash flow has already taken in, for the one consumer that has to avoid importing it twice.
 *
 * <p><b>Separate from {@link CashFlowSkeletonModuleApi} because the cost is different in kind.</b> The
 * skeleton is O(1) in the history; this grows with it. Putting the two behind one interface would
 * show a method whose cost is proportional to four years of transactions to three consumers that
 * need none of it - and the contract already refuses to make this a field on the skeleton for
 * exactly that reason.
 *
 * <p>One consumer: {@code ingestion-staging}, whose row validator uses the answer to mark a row
 * {@code DUPLICATE}.
 */
public interface CashFlowImportQueryModuleApi extends ModuleApi {

    /**
     * Everything this cash flow has taken in from a bank statement, indexed by the bank's own id.
     *
     * <p>What a consumer needs to tell a transaction it has not seen from one it imported last
     * week. The answer decides whether a staged row is marked {@code DUPLICATE} - which also keeps
     * it out of the import entirely, rather than letting the aggregate answer with the id it gave
     * the row the first time and leaving the caller to notice.
     *
     * <p>Until cashflow started storing {@code bankTransactionId} there was nothing to answer with:
     * the HTTP client returned an empty set with a comment saying the API might report these one
     * day, and the test double filled it with {@code CashChangeId}s from a different namespace - so
     * the duplicate check compared against nothing and could never fire.
     *
     * <p><b>A separate method rather than a field on the skeleton, deliberately.</b>
     * {@link CashFlowSkeletonModuleApi#skeletonOf} answers identically for a cash flow with four years of
     * history and one created a minute ago, which is the property that makes it cheap enough to
     * fetch for a single boolean. Four hundred entries would end that, and every caller that only
     * wants the lifecycle phase would pay for them.
     *
     * @throws CashFlowNotFoundException when no such cash flow exists
     * @see ImportedTransactions for why this is an indexed type and not a {@code Set}
     */
    ImportedTransactions alreadyImported(CashFlowId cashFlowId);
}
