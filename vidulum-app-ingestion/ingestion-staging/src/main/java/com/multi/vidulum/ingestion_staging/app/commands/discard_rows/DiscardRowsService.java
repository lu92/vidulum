package com.multi.vidulum.ingestion_staging.app.commands.discard_rows;

import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.RowsDiscarded;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.saga.discard_rows.DiscardRows;
import com.multi.vidulum.ingestion_staging.domain.DomainIngestionRowRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;

/**
 * Throws away one session's rows, and only that session's.
 *
 * <p>The last link of the compensation chain - UNIMPORT, then UNLEARN, then this - so by the time it
 * runs the money is already back out of the cash flow and the patterns are forgotten. What it removes
 * is the staging copy, which has a TTL anyway; doing it explicitly is what makes a compensated session
 * leave nothing behind rather than nothing for a day.
 *
 * <p><b>Scoped by session, which is the whole safety property.</b> Two imports into one cash flow can
 * be in flight at once, and a delete by cash flow would take the other one's rows with it. The
 * repository's own method is {@code deleteBySession} for the same reason.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DiscardRowsService {

    private final DomainIngestionRowRepository repository;
    private final Clock clock;

    public StepReply discard(DiscardRows instruction) {
        try {
            long removed = repository.deleteBySession(SessionId.of(instruction.sessionId()));

            log.debug("discarded {} rows of session {}", removed, instruction.sessionId());

            return StepReply.succeeded(instruction.sessionId(), stepIdOf(instruction),
                    IngestionStep.DISCARD_ROWS, instruction.instructionId(),
                    new RowsDiscarded((int) removed), clock.instant());
        } catch (RuntimeException broke) {
            log.warn("discarding session {}'s rows broke: {}",
                    instruction.sessionId(), broke.getMessage());
            return StepReply.failed(instruction.sessionId(), stepIdOf(instruction),
                    IngestionStep.DISCARD_ROWS, instruction.instructionId(),
                    new Failure(ErrorCode.INGESTION_STEP_FAILED, broke.getMessage(), true,
                            IngestionStep.DISCARD_ROWS),
                    clock.instant());
        }
    }

    private static String stepIdOf(DiscardRows instruction) {
        return instruction.instructionId() + "#" + instruction.attempt();
    }
}
