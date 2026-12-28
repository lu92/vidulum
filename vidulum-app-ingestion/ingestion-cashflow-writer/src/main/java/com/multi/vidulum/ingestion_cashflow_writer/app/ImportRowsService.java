package com.multi.vidulum.ingestion_cashflow_writer.app;

import com.multi.vidulum.cashflow.api.CashFlowImportModuleApi;
import com.multi.vidulum.cashflow.api.HistoricalCashChange;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.error.BusinessException;
import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.ImportProgress;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.RowsImported;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.StepReplyPublisher;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRows;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;
import com.multi.vidulum.ingestion_conductor.api.value.RejectedRow;
import com.multi.vidulum.ingestion_staging.api.IngestionRowsApi;
import com.multi.vidulum.ingestion_staging.api.RowFilter;
import com.multi.vidulum.ingestion_staging.api.RowPage;
import com.multi.vidulum.ingestion_staging.api.StagedRowView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Puts the resolved rows into the cash flow, and says how far it has got while doing it.
 *
 * <h2>Progress that finally has a consumer</h2>
 *
 * <p>The module being replaced runs the import inside the HTTP request thread and emits an
 * {@code ImportProgressEvent} every ten transactions to a topic <b>with no consumer in the reactor at
 * all</b>. Here every {@code progressEvery} rows becomes a {@code StepReply(PARTIAL)} that the conductor
 * books onto the session, which is what the screen renders - so the owner can close the tab and come
 * back.
 *
 * <h2>One failed row is one failed row</h2>
 *
 * <p>The loop carries on and the failure is recorded against that row with its
 * {@code bankTransactionId}. A non-empty {@code failed} makes the session
 * {@code PARTIALLY_IMPORTED} - a result the owner can attest the rest of, not a reason to undo 380
 * good rows. A refusal of the <i>whole</i> import is different: it is a business exception, it will
 * refuse again, and it ends the step as {@code REJECTED} with nothing retried.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ImportRowsService {

    private static final int DEFAULT_PAGE = 100;

    private final CashFlowImportModuleApi cashFlowImportApi;
    private final IngestionRowsApi rows;
    private final StepReplyPublisher replies;
    private final Clock clock;

    /**
     * @return the final reply; the PARTIAL ones are published as it goes, because progress is only
     *         worth anything while the step is still running
     */
    public StepReply importRows(ImportRows instruction) {
        SessionId sessionId = SessionId.of(instruction.sessionId());
        int pageSize = instruction.batchSize() > 0 ? instruction.batchSize() : DEFAULT_PAGE;
        int progressEvery = instruction.progressEvery() > 0 ? instruction.progressEvery() : 50;

        List<ImportedPair> imported = new ArrayList<>();
        List<RejectedRow> failed = new ArrayList<>();
        int total = (int) rows.countsOf(sessionId).valid();
        int sinceLastReport = 0;

        for (int page = 0; ; page++) {
            RowPage fetched = rows.rowsOf(sessionId, RowFilter.valid(), page, pageSize);
            if (fetched.rows().isEmpty()) {
                break;
            }
            for (StagedRowView row : fetched.rows()) {
                try {
                    CashChangeId cashChangeId =
                            cashFlowImportApi.importHistorical(instruction.cashFlowId(), toCashChange(row));
                    imported.add(new ImportedPair(row.rowId(),
                            row.original().bankTransactionId(), cashChangeId));
                } catch (BusinessException refusal) {
                    if (refusesTheWholeImport(refusal)) {
                        // Not this row's problem - the cash flow is not accepting anything. Trying
                        // again cannot make it accept, so the saga must not retry.
                        log.warn("cash flow {} refuses the import outright: {}",
                                instruction.cashFlowId().id(), refusal.getMessage());
                        return StepReply.rejected(instruction.sessionId(), stepIdOf(instruction),
                                IngestionStep.IMPORT, instruction.instructionId(),
                                new Failure(refusal.getErrorCode(), refusal.getMessage(), false,
                                        IngestionStep.IMPORT),
                                clock.instant());
                    }
                    failed.add(rejected(row, refusal.getErrorCode(), refusal.getMessage()));
                } catch (RuntimeException broke) {
                    failed.add(rejected(row, ErrorCode.INGESTION_STEP_FAILED, broke.getMessage()));
                }

                if (++sinceLastReport >= progressEvery) {
                    publishProgress(instruction, imported.size(), failed.size(), total);
                    sinceLastReport = 0;
                }
            }
            if (!fetched.hasMore()) {
                break;
            }
        }

        // PARTIAL when anything failed, so the session becomes PARTIALLY_IMPORTED rather than claiming
        // a clean import of fewer rows than the statement had.
        Instant now = clock.instant();
        RowsImported outcome = new RowsImported(imported, failed);
        return outcome.isComplete()
                ? StepReply.succeeded(instruction.sessionId(), stepIdOf(instruction), IngestionStep.IMPORT,
                instruction.instructionId(), outcome, now)
                : StepReply.partial(instruction.sessionId(), stepIdOf(instruction), IngestionStep.IMPORT,
                instruction.instructionId(), outcome, now);
    }

    /**
     * A row as the cash flow understands it. <b>The only place in the whole project that does this.</b>
     *
     * <p>Three of these arguments are deliberate repetitions of the module being replaced, and each has
     * its own test:
     *
     * <ul>
     *   <li>{@code money()} straight off the canonical row, so the {@code BigDecimal} scale is
     *       untouched - {@code 1234.50} must not become {@code 1234.5}, which is equal under
     *       {@code compareTo} and not under {@code equals}.
     *   <li><b>{@code dueDate == paidDate}</b>, because a bank statement knows no due date. Inventing
     *       one would be inventing data.
     *   <li>{@code bankTransactionId}, on which the import's idempotency rests - the field that, as the
     *       old handler's own comment puts it, "was available all along and simply never crossed the
     *       boundary".
     * </ul>
     */
    static HistoricalCashChange toCashChange(StagedRowView row) {
        ZonedDateTime paidDate = paidDateOf(row);
        return new HistoricalCashChange(
                row.resolution() == null ? null : row.resolution().category(),
                row.original().name(),
                row.original().effectiveDescription(),
                row.original().money(),
                row.original().type(),
                paidDate,
                paidDate,
                row.selfTransfer(),
                row.original().bankTransactionId());
    }

    /**
     * UTC midnight, for the reason stated in the validator: the canonical row carries a
     * {@code LocalDate}, so any zone chosen here is an invention - and inventing the <i>server's</i>
     * zone is how one CSV produced different data per deployment.
     */
    private static ZonedDateTime paidDateOf(StagedRowView row) {
        return row.original().operationDate().atStartOfDay(ZoneOffset.UTC);
    }

    /**
     * Whether the refusal is about the cash flow rather than about this row.
     *
     * <p>Read off the {@code ErrorCode}, not off the exception type, because the codes are the
     * vocabulary both sides already share - and getting this wrong in the generous direction would mean
     * trying 381 rows against a cash flow that refused the first one.
     */
    private static boolean refusesTheWholeImport(BusinessException refusal) {
        return refusal.getErrorCode() == ErrorCode.CASHFLOW_CLOSED
                || refusal.getErrorCode() == ErrorCode.CASHFLOW_NOT_FOUND;
    }

    private static RejectedRow rejected(StagedRowView row, ErrorCode code, String message) {
        return new RejectedRow(row.rowId(), row.lineNo(), code, message);
    }

    private void publishProgress(ImportRows instruction, int imported, int failed, int total) {
        replies.publish(StepReply.partial(instruction.sessionId(), stepIdOf(instruction), IngestionStep.IMPORT,
                instruction.instructionId(), new ImportProgress(imported, failed, total), clock.instant()));
    }

    private static String stepIdOf(ImportRows instruction) {
        return instruction.instructionId() + "#" + instruction.attempt();
    }
}
