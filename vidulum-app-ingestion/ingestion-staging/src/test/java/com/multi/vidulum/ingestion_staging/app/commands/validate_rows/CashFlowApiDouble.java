package com.multi.vidulum.ingestion_staging.app.commands.validate_rows;

import com.multi.vidulum.cashflow.api.CashChangeCountsByStatus;
import com.multi.vidulum.cashflow.api.CashFlowModuleApi;
import com.multi.vidulum.cashflow.api.DeletedExpectedCashChanges;
import com.multi.vidulum.cashflow.api.RollbackResult;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.cashflow.api.ExpectedCashChange;
import com.multi.vidulum.cashflow.api.HistoricalCashChange;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;

import java.util.List;

/**
 * Everything of {@link CashFlowModuleApi} that staging must never call, refused out loud.
 *
 * <p>Staging asks the cash flow exactly <b>two</b> questions - {@code skeletonOf} and
 * {@code alreadyImported} - and those two are left abstract so each test answers them its own way. The
 * other seven methods are not missing from this double; they are <b>refusals</b>, and that is the
 * point: writing a category or importing a row is the writer's job, rolling back is the conductor's,
 * and a test that stumbles into one of them should fail naming the method rather than quietly succeed
 * against a null.
 *
 * <p>Shared by the tests in this package rather than copied into each. Two doubles for one contract is
 * the shape of defect where one of them keeps answering after the contract has moved on.
 */
abstract class CashFlowApiDouble implements CashFlowModuleApi {

    @Override
    public boolean exists(CashFlowId cashFlowId) {
        throw new UnsupportedOperationException("ask skeletonOf - it answers existence and phase at once");
    }

    @Override
    public void createCategory(CashFlowId cashFlowId, CategoryName category, CategoryName parent,
                               Type type, boolean provisional) {
        throw new UnsupportedOperationException("only the writer may create categories");
    }

    @Override
    public CashChangeId importHistorical(CashFlowId cashFlowId, HistoricalCashChange change) {
        throw new UnsupportedOperationException("only the writer may import");
    }

    @Override
    public List<CashChangeId> appendExpected(CashFlowId cashFlowId, String sourceRuleId,
                                             List<ExpectedCashChange> changes) {
        throw new UnsupportedOperationException("not ingestion's business");
    }

    @Override
    public DeletedExpectedCashChanges deleteExpected(CashFlowId cashFlowId, String sourceRuleId,
                                                     List<CashChangeId> cashChangeIds) {
        throw new UnsupportedOperationException("not ingestion's business");
    }

    @Override
    public CashChangeCountsByStatus countCashChangesByStatus(CashFlowId cashFlowId,
                                                             String sourceRuleId) {
        throw new UnsupportedOperationException("not ingestion's business");
    }

    @Override
    public RollbackResult rollbackImport(CashFlowId cashFlowId, boolean deleteCategories) {
        throw new UnsupportedOperationException("only the writer may roll back");
    }
}
