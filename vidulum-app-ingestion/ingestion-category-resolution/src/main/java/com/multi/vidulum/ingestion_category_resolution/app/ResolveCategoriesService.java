package com.multi.vidulum.ingestion_category_resolution.app;

import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.CategoriesResolved;
import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategories;
import com.multi.vidulum.ingestion_conductor.api.value.CategoryPlan;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Map;

/**
 * The RESOLVE step, answering with everything settled and nothing open.
 *
 * <p>What it does today is the fallback and only the fallback - see {@link FallbackCategoryResolver}
 * for where each category comes from. The point of it existing in this shape is {@code Z4}: a statement
 * that goes in end to end with no question and no model, so the skeleton can be proved before the
 * intelligence is written.
 *
 * <p><b>It answers with an empty {@code open} list, and that is load-bearing.</b> The saga reads that
 * list to decide what happens next: empty means carry on to applying the decisions, non-empty on the
 * first pass means ask the model, non-empty on the second means ask the owner. A resolver that left
 * groups open here would send the conductor to a classifier that has no worker.
 *
 * <p>Suggestions are accepted and ignored for now. On pass two they carry the model's guesses, and
 * taking them into account is {@code R4} - the signature already has them so the contract does not have
 * to change when it does.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResolveCategoriesService {

    private final FallbackCategoryResolver fallback;
    private final Clock clock;

    public StepReply resolve(ResolveCategories instruction) {
        try {
            Map<GroupKey, Resolution> settled = fallback.resolve(instruction.groups());
            CategoryPlan plan = fallback.planFor(settled, instruction.categories());

            log.debug("resolved {} groups of session {} by fallback, {} categories to provision: {}",
                    settled.size(), instruction.sessionId(), plan.size(),
                    plan.entries().stream().map(entry -> entry.name().name() + "/" + entry.type())
                            .toList());

            return StepReply.succeeded(instruction.sessionId(), stepIdOf(instruction),
                    IngestionStep.RESOLVE, instruction.instructionId(),
                    new CategoriesResolved(settled, List.of(), plan), clock.instant());
        } catch (RuntimeException broke) {
            log.warn("resolving session {} broke: {}", instruction.sessionId(), broke.getMessage());
            return StepReply.failed(instruction.sessionId(), stepIdOf(instruction),
                    IngestionStep.RESOLVE, instruction.instructionId(),
                    new Failure(ErrorCode.INGESTION_STEP_FAILED, broke.getMessage(), true,
                            IngestionStep.RESOLVE),
                    clock.instant());
        }
    }

    private static String stepIdOf(ResolveCategories instruction) {
        return instruction.instructionId() + "#" + instruction.attempt();
    }
}
