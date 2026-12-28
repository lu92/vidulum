package com.multi.vidulum.cashflow.domain.snapshots;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.cashflow.domain.*;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Money;

import java.time.ZonedDateTime;

public record CashChangeSnapshot(
        CashChangeId cashChangeId,
        Name name,
        Description description,
        Money money,
        Type type,
        CategoryName categoryName,
        CashChangeStatus status,
        ZonedDateTime created,
        ZonedDateTime dueDate,
        ZonedDateTime endDate,
        String sourceRuleId,
        boolean selfTransfer,
        BankTransactionId bankTransactionId) {
}
