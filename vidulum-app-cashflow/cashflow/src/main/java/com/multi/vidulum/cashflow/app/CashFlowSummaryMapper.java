package com.multi.vidulum.cashflow.app;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.cashflow.domain.snapshots.CashChangeSnapshot;
import com.multi.vidulum.cashflow.domain.snapshots.CashFlowSnapshot;
import com.multi.vidulum.common.Checksum;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class CashFlowSummaryMapper {

    public CashFlowDto.CashFlowSummaryJson mapCashFlow(CashFlowSnapshot cashFlowSnapshot) {
        Map<String, CashFlowDto.CashChangeSummaryJson> cashChanges = cashFlowSnapshot.cashChanges().values()
                .stream()
                .map(this::mapCashChange)
                .collect(Collectors.toUnmodifiableMap(
                        CashFlowDto.CashChangeSummaryJson::getCashChangeId,
                        Function.identity()
                ));

        return CashFlowDto.CashFlowSummaryJson.builder()
                .cashFlowId(cashFlowSnapshot.cashFlowId().id())
                .userId(cashFlowSnapshot.userId().getId())
                .name(cashFlowSnapshot.name().name())
                .description(cashFlowSnapshot.description().description())
                .bankAccount(cashFlowSnapshot.bankAccount())
                .status(cashFlowSnapshot.status())
                .activePeriod(cashFlowSnapshot.activePeriod())
                .startPeriod(cashFlowSnapshot.startPeriod())
                .cashChanges(cashChanges)
                .inflowCategories(cashFlowSnapshot.inflowCategories())
                .outflowCategories(cashFlowSnapshot.outflowCategories())
                .created(cashFlowSnapshot.created())
                .lastModification(cashFlowSnapshot.lastModification())
                .importCutoffDateTime(cashFlowSnapshot.importCutoffDateTime())
                .lastMessageChecksum(Optional.ofNullable(cashFlowSnapshot.lastMessageChecksum())
                        .map(Checksum::checksum)
                        .orElse(null))
                .build();
    }

    public CashFlowDto.CashFlowDetailJson mapCashFlowDetails(CashFlowSnapshot cashFlowSnapshot) {
        return CashFlowDto.CashFlowDetailJson.builder()
                .cashFlowId(cashFlowSnapshot.cashFlowId().id())
                .userId(cashFlowSnapshot.userId().getId())
                .name(cashFlowSnapshot.name().name())
                .description(cashFlowSnapshot.description().description())
                .bankAccount(cashFlowSnapshot.bankAccount())
                .status(cashFlowSnapshot.status())
                .inflowCategories(cashFlowSnapshot.inflowCategories())
                .outflowCategories(cashFlowSnapshot.outflowCategories())
                .created(cashFlowSnapshot.created())
                .lastModification(cashFlowSnapshot.lastModification())
                .build();
    }

    private CashFlowDto.CashChangeSummaryJson mapCashChange(CashChangeSnapshot snapshot) {
        return CashFlowDto.CashChangeSummaryJson.builder()
                .cashChangeId(snapshot.cashChangeId().id())
                .name(snapshot.name().name())
                .description(snapshot.description().description())
                .money(snapshot.money())
                .type(snapshot.type())
                .categoryName(snapshot.categoryName().name())
                .status(snapshot.status())
                .created(snapshot.created())
                .dueDate(snapshot.dueDate())
                .endDate(snapshot.endDate())
                .sourceRuleId(snapshot.sourceRuleId())
                .selfTransfer(snapshot.selfTransfer())
                // On the wire so that a consumer in another process can ask which source
                // transactions a cash flow already holds - which is exactly what
                // HttpCashFlowServiceClient.extractTransactionIds could not answer before.
                .bankTransactionId(snapshot.bankTransactionId() == null ? null
                        : snapshot.bankTransactionId().value())
                .build();
    }
}
