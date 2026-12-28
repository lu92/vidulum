package com.multi.vidulum.ingestion_staging.app.commands.validate_rows;

import com.multi.vidulum.cashflow.api.CashFlowImportQueryModuleApi;
import com.multi.vidulum.cashflow.api.CashFlowSkeletonModuleApi;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.cashflow.api.forecast.CashFlowForecastApi;
import com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView;
import com.multi.vidulum.common.BankAccountId;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.RowsValidated;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRows;
import com.multi.vidulum.ingestion_conductor.api.value.DuplicateRow;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_conductor.api.value.RejectedRow;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;
import com.multi.vidulum.ingestion_staging.domain.DomainIngestionRowRepository;
import com.multi.vidulum.ingestion_staging.domain.IngestionRowEntity;
import com.multi.vidulum.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Map;

/**
 * Judges a statement's rows, stores them, and answers with what they came to.
 *
 * <h2>Three external questions for 402 rows, not 1 206</h2>
 *
 * <p>The import window, the already-imported transactions and the month statuses are each asked
 * <b>once for the whole batch</b> and handed to a pure {@link RowValidator}. Asking per row would be
 * the same answers fetched 402 times; the measurement that makes this family worth building is
 * precisely that the number of questions does not grow with the number of rows. The owner's own
 * accounts make a fourth, and they are already in the instruction - see {@code ValidateRows} for why
 * they could not be asked from here at all.
 *
 * <p>The owner comes from the instruction, never from the skeleton: the conductor has it from the JWT, and
 * reading it back off the aggregate would be asking cashflow a question we already know the answer to.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ValidateRowsService {

    /** Three names a person can see, which is what makes a group decidable without opening the rows. */
    private static final int SAMPLES_PER_GROUP = 3;

    private final CashFlowSkeletonModuleApi cashFlowSkeletonApi;
    private final CashFlowImportQueryModuleApi cashFlowImportQueryApi;
    private final CashFlowForecastApi forecastApi;
    private final DomainIngestionRowRepository repository;
    private final Clock clock;

    /** How long a session's rows live once written. Externalised by task K13. */
    @Value("${vidulum.ingestion.rows.ttl:PT24H}")
    private Duration rowsTtl = Duration.ofHours(24);

    public StepReply validate(ValidateRows instruction) {
        Instant now = clock.instant();
        ZonedDateTime nowAt = now.atZone(ZoneOffset.UTC);

        try {
            CashFlowSkeletonView skeleton = cashFlowSkeletonApi.skeletonOf(instruction.cashFlowId());

            // Step 0a of specification 05, and the first thing asked: a statement from another account
            // is not a file with bad rows, it is the wrong file. Asked before anything is written,
            // because the alternative is what happens today - the periods of the two fixtures overlap
            // for the whole of 2025, so Pekao's statement imports into a Nest cash flow in silence and
            // the only complaint arrives at balance attestation, long after the money is in.
            Optional<StepReply> wrongAccount = refusalIfAnotherAccount(instruction, skeleton, now);
            if (wrongAccount.isPresent()) {
                return wrongAccount.get();
            }

            RowValidator validator = new RowValidator(
                    skeleton.importWindow(),
                    forecastApi.monthStatusesOf(instruction.cashFlowId()),
                    cashFlowImportQueryApi.alreadyImported(instruction.cashFlowId()),
                    instruction.ownedAccounts(),
                    OwnedAccounts.of(List.of(skeleton.bankAccount().value())),
                    skeleton.isOpen());

            List<IngestionRowEntity> stored = new ArrayList<>();
            List<RejectedRow> rejected = new ArrayList<>();
            List<DuplicateRow> duplicates = new ArrayList<>();
            int valid = 0;

            int lineNo = firstLineOf(instruction);
            for (CanonicalRow row : instruction.rows()) {
                RowValidator.Verdict verdict = validator.judge(row, nowAt);
                String rowId = rowIdOf(instruction, row);

                stored.add(IngestionRowEntity.builder()
                        .rowId(rowId)
                        .sessionId(instruction.sessionId())
                        .cashFlowId(instruction.cashFlowId().id())
                        .lineNo(lineNo)
                        .original(row)
                        .status(verdict.status())
                        .errors(verdict.errors())
                        .duplicateOfCashChangeId(verdict.duplicateOfCashChangeId())
                        .selfTransfer(verdict.selfTransfer())
                        .groupKey(verdict.groupKey().value())
                        .createdAt(now)
                        .expiresAt(now.plus(rowsTtl))
                        .build());

                switch (verdict.status()) {
                    case VALID -> valid++;
                    case DUPLICATE -> duplicates.add(new DuplicateRow(rowId, row.bankTransactionId(),
                            com.multi.vidulum.common.CashChangeId.of(verdict.duplicateOfCashChangeId())));
                    case REJECTED -> rejected.add(new RejectedRow(rowId, lineNo,
                            ErrorCode.INGESTION_INVALID_CSV,
                            String.join("; ", verdict.errors())));
                }
                lineNo++;
            }

            repository.saveAll(stored);

            return StepReply.succeeded(instruction.sessionId(), stepIdOf(instruction), IngestionStep.VALIDATE,
                    instruction.instructionId(),
                    new RowsValidated(stored.size(), valid, duplicates.size(), rejected.size(),
                            groupsOf(stored), rejected, duplicates),
                    now);
        } catch (RuntimeException broke) {
            // Nothing swallowed: a failure here is the saga's to act on, not a line in a log.
            log.warn("validating session {} broke: {}", instruction.sessionId(), broke.getMessage());
            return StepReply.failed(instruction.sessionId(), stepIdOf(instruction), IngestionStep.VALIDATE,
                    instruction.instructionId(),
                    new Failure(ErrorCode.INGESTION_STEP_FAILED, broke.getMessage(), true,
                            IngestionStep.VALIDATE),
                    now);
        }
    }

    /**
     * The groups, which are the real product of this step.
     *
     * <p><b>Built from the valid rows alone.</b> A duplicate is already in the cash flow and a rejected
     * row is never going in, so counting either towards a group's total would make the materiality
     * filter weigh money that is not at stake - and the filter is what decides which groups are worth
     * asking the owner about.
     *
     * <p>{@code valueShare} is each group's share of the batch's absolute value, so the shares sum to
     * one. That invariant is the thing worth asserting; the absolute number of groups is a fact only
     * after a run against a real file (task M4).
     */
    private static List<GroupSummary> groupsOf(List<IngestionRowEntity> rows) {
        Map<String, Aggregate> byKey = new LinkedHashMap<>();
        for (IngestionRowEntity row : rows) {
            if (row.getStatus() != ValidationStatus.VALID) {
                continue;
            }
            byKey.computeIfAbsent(row.getGroupKey(), key -> new Aggregate(row)).add(row);
        }

        BigDecimal total = byKey.values().stream()
                .map(aggregate -> aggregate.total.abs())
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<GroupSummary> groups = new ArrayList<>();
        byKey.forEach((key, aggregate) -> groups.add(new GroupSummary(
                new GroupKey(key), aggregate.type, aggregate.rowCount,
                Money.of(aggregate.total, aggregate.currency), aggregate.samples,
                aggregate.merchant, aggregate.bankCategory, aggregate.classificationWord,
                aggregate.selfTransfer,
                total.signum() == 0 ? 0.0
                        : aggregate.total.abs().divide(total, 10, RoundingMode.HALF_UP).doubleValue())));
        return groups;
    }

    /**
     * A stable row id, derived rather than generated.
     *
     * <p>So that retrying VALIDATE with the same instruction writes over the same 402 documents instead of
     * adding 402 more - the import is idempotent by {@code bankTransactionId} and this step has to be
     * idempotent too, or a redelivered instruction doubles the statement in the row store.
     */
    private static String rowIdOf(ValidateRows instruction, CanonicalRow row) {
        return instruction.sessionId() + ":" + row.bankTransactionId().value();
    }

    /** Line 1 is the header, so the first data row of the first chunk is line 2. */
    private static int firstLineOf(ValidateRows instruction) {
        return 2 + instruction.chunkIndex() * Math.max(1, instruction.rows().size());
    }

    private static String stepIdOf(ValidateRows instruction) {
        return instruction.instructionId() + "#" + instruction.attempt();
    }

    /** One group being accumulated. */
    private static final class Aggregate {

        private final Type type;
        private final String currency;
        private final String merchant;
        private final String bankCategory;
        private final String classificationWord;
        private final boolean selfTransfer;
        private final List<String> samples = new ArrayList<>();
        private BigDecimal total = BigDecimal.ZERO;
        private int rowCount;

        private Aggregate(IngestionRowEntity first) {
            CanonicalRow row = first.getOriginal();
            this.type = row.type();
            this.currency = row.currency();
            this.merchant = row.merchant();
            this.bankCategory = row.effectiveBankCategory();
            this.classificationWord = row.effectiveClassification().name();
            this.selfTransfer = first.isSelfTransfer();
        }

        private void add(IngestionRowEntity row) {
            rowCount++;
            total = total.add(row.getOriginal().amount());
            if (samples.size() < SAMPLES_PER_GROUP) {
                samples.add(row.getOriginal().name());
            }
        }
    }

    /**
     * Why this cash flow would refuse the whole statement, or empty if it recognises the account.
     *
     * <p><b>The check the contract was given a method for and nobody called.</b>
     * {@code CashFlowSkeletonView.isSameAccount} shipped with X7 specifically so this could be asked,
     * and until now its only callers were its own test and {@code OwnedAccounts} - which answers a
     * different question, about the <i>counterparty</i> being one of the owner's accounts.
     *
     * <p>It tolerates the spellings a real file uses: {@code isSameAccount} drops a country prefix when
     * exactly one side carries one, so a bare NRB in the statement still matches an IBAN on the cash
     * flow. What it will not tolerate is a different account.
     */
    private Optional<StepReply> refusalIfAnotherAccount(ValidateRows instruction,
                                                        CashFlowSkeletonView skeleton, Instant now) {

        Optional<BankAccountId> claimed = whoseStatementThisIs(instruction.rows());
        if (claimed.isEmpty() || skeleton.isSameAccount(claimed.get())) {
            return Optional.empty();
        }

        BankAccountId statement = claimed.get();
        log.warn("session {} carries a statement for {} but the cash flow is for {} - refusing",
                instruction.sessionId(), statement.value(), skeleton.bankAccount().value());

        // REJECTED, not FAILED: retrying will not make the file belong to this cash flow, and the saga
        // compensates a failure while it ends a refusal.
        return Optional.of(StepReply.rejected(
                instruction.sessionId(),
                stepIdOf(instruction),
                IngestionStep.VALIDATE,
                instruction.instructionId(),
                new Failure(ErrorCode.INGESTION_STATEMENT_ACCOUNT_MISMATCH,
                        // Both numbers, because only the owner can tell which of the two is the
                        // mistake: the wrong file uploaded, or the cash flow made for the wrong account.
                        "this statement is for account " + statement.value()
                                + " but this cash flow is for " + skeleton.bankAccount().value(),
                        false,
                        IngestionStep.VALIDATE),
                now));
    }


    /**
     * Whose account this statement is about, decided once for the whole file.
     *
     * <p><b>By majority, not by agreement.</b> Measured on the two fixtures: Nest names one account on
     * all 402 rows, but Pekao names its main account on <b>784 of 791</b> and three other spellings on
     * the remaining seven - a second account of the owner's, and one written as a bare NRB. A rule
     * requiring every row to match would refuse a real statement; a rule reading the first row would
     * hand the verdict to whichever end the bank exported from.
     *
     * <p><b>Silence is not a mismatch.</b> A statement whose account columns are all empty says nothing
     * about whose it is, and refusing it would be inventing evidence. Some banks do not export the
     * column at all, so this answers empty and the import goes on - balance attestation is still there
     * as the slower check.
     *
     * <p>Whole-file rather than per-row: the owner's account appears in every row, so asking 402 times
     * answers the same thing 402 times, and a row is not individually wrong for coming from another
     * account - the <b>file</b> is.
     */
    private static Optional<BankAccountId> whoseStatementThisIs(List<CanonicalRow> rows) {
        Map<BankAccountId, Integer> counted = new LinkedHashMap<>();
        for (CanonicalRow row : rows) {
            String account = row.ownerAccount();
            if (account != null && !account.isBlank()) {
                // BankAccountId strips whitespace and upper-cases, so two spellings of one account
                // count as one. A hand-written trim() here would be a weaker second copy of a
                // normalisation the type already does, and would let a spreadsheet's
                // "'98124014441111001078171074" split the majority.
                counted.merge(new BankAccountId(account), 1, Integer::sum);
            }
        }
        return counted.entrySet().stream()
                // Highest count wins; ties go to the first seen, so the answer is stable for a given
                // file rather than depending on map iteration.
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey);
    }

}
