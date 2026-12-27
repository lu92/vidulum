package com.multi.vidulum.ingestion_staging.app.commands.mark_imported;

import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.ImportMarked;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.saga.mark_imported.MarkImported;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;
import com.multi.vidulum.ingestion_staging.domain.DomainIngestionRowRepository;
import com.multi.vidulum.ingestion_staging.domain.IngestionRowEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes down which row became which cash change.
 *
 * <p>The answer to "what would an undo have to remove", and the only place the two sides of the import
 * are tied together: the cash flow minted the ids, the row store knows which statement line each one
 * came from.
 *
 * <p><b>An unknown row id is skipped, not refused.</b> A pair naming a row this session does not have
 * is either a redelivered instruction from a session whose rows have since expired, or a worker that
 * imported something the store never saw - and neither is worth failing a step that has already put
 * money in the cash flow. It is counted out of the result rather than silently dropped, so the saga's
 * count and the store's agree or visibly do not.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MarkImportedService {

    private final DomainIngestionRowRepository repository;
    private final Clock clock;

    public StepReply mark(MarkImported instruction) {
        SessionId sessionId = SessionId.of(instruction.sessionId());

        try {
            Map<String, IngestionRowEntity> bySelf = new LinkedHashMap<>();
            repository.findAllBySession(sessionId).forEach(row -> bySelf.put(row.getRowId(), row));

            List<IngestionRowEntity> touched = new ArrayList<>();
            int unknown = 0;
            for (ImportedPair pair : instruction.pairs()) {
                IngestionRowEntity row = bySelf.get(pair.rowId());
                if (row == null) {
                    unknown++;
                    continue;
                }
                row.markImported(pair.cashChangeId().id());
                touched.add(row);
            }

            repository.saveAll(touched);

            if (unknown > 0) {
                log.warn("{} of session {}'s {} pairs name rows this session does not hold - marked {}",
                        unknown, instruction.sessionId(), instruction.pairs().size(), touched.size());
            }

            return StepReply.succeeded(instruction.sessionId(), stepIdOf(instruction),
                    IngestionStep.MARK_IMPORTED, instruction.instructionId(),
                    new ImportMarked(touched.size()), clock.instant());
        } catch (RuntimeException broke) {
            log.warn("marking session {} as imported broke: {}",
                    instruction.sessionId(), broke.getMessage());
            return StepReply.failed(instruction.sessionId(), stepIdOf(instruction),
                    IngestionStep.MARK_IMPORTED, instruction.instructionId(),
                    new Failure(ErrorCode.INGESTION_STEP_FAILED, broke.getMessage(), true,
                            IngestionStep.MARK_IMPORTED),
                    clock.instant());
        }
    }

    private static String stepIdOf(MarkImported instruction) {
        return instruction.instructionId() + "#" + instruction.attempt();
    }
}
