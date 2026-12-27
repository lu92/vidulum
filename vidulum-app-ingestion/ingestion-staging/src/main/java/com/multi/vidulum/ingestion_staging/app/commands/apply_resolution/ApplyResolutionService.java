package com.multi.vidulum.ingestion_staging.app.commands.apply_resolution;

import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.ResolutionApplied;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.saga.apply_resolution.ApplyResolution;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_staging.domain.DomainIngestionRowRepository;
import com.multi.vidulum.ingestion_staging.domain.IngestionRowEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Carries one decision per group down onto that group's rows.
 *
 * <p>This is where 22 decisions become 381 categorised rows, and it is the reason the whole pipeline
 * asks about groups: the owner answers once and this step multiplies the answer by however many rows
 * the group turned out to have.
 *
 * <p><b>One query for the whole session, not one per group.</b> Twenty-two groups fetched separately
 * would be twenty-two round trips to answer a question the session already knows the answer to - and on
 * a card-heavy statement it is a hundred and sixty-five. The rows are read once and matched in memory.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApplyResolutionService {

    private final DomainIngestionRowRepository repository;
    private final Clock clock;

    public StepReply apply(ApplyResolution instruction) {
        SessionId sessionId = SessionId.of(instruction.sessionId());

        try {
            List<IngestionRowEntity> rows = repository.findAllBySession(sessionId);
            Map<GroupKey, Resolution> byGroup = instruction.groupMappings();

            List<IngestionRowEntity> touched = new ArrayList<>();
            for (IngestionRowEntity row : rows) {
                Resolution settled = row.getGroupKey() == null ? null
                        : byGroup.get(new GroupKey(row.getGroupKey()));
                if (settled == null) {
                    continue;
                }
                row.resolveWith(settled);
                if (row.isResolved()) {
                    touched.add(row);
                }
            }

            repository.saveAll(touched);

            int stillUnresolved = (int) rows.stream()
                    .filter(row -> row.getStatus() == com.multi.vidulum.ingestion_staging.api
                            .ValidationStatus.VALID)
                    .filter(row -> !row.isResolved())
                    .count();

            log.debug("resolved {} of session {}'s rows, {} still open",
                    touched.size(), instruction.sessionId(), stillUnresolved);

            return StepReply.succeeded(instruction.sessionId(), stepIdOf(instruction),
                    IngestionStep.APPLY_RESOLUTION, instruction.instructionId(),
                    new ResolutionApplied(touched.size(), stillUnresolved), clock.instant());
        } catch (RuntimeException broke) {
            log.warn("applying the resolution of session {} broke: {}",
                    instruction.sessionId(), broke.getMessage());
            return StepReply.failed(instruction.sessionId(), stepIdOf(instruction),
                    IngestionStep.APPLY_RESOLUTION, instruction.instructionId(),
                    new Failure(ErrorCode.INGESTION_STEP_FAILED, broke.getMessage(), true,
                            IngestionStep.APPLY_RESOLUTION),
                    clock.instant());
        }
    }

    private static String stepIdOf(ApplyResolution instruction) {
        return instruction.instructionId() + "#" + instruction.attempt();
    }
}
