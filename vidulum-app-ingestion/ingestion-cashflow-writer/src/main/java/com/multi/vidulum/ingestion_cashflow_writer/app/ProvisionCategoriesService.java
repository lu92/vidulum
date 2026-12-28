package com.multi.vidulum.ingestion_cashflow_writer.app;

import com.multi.vidulum.cashflow.api.CashFlowImportModuleApi;
import com.multi.vidulum.cashflow.api.error.CategoryAlreadyExistsException;
import com.multi.vidulum.common.error.BusinessException;
import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_conductor.api.CategoriesProvisioned;
import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategories;
import com.multi.vidulum.ingestion_conductor.api.value.CategoryPlan;
import com.multi.vidulum.ingestion_conductor.api.value.CategoryPlanEntry;
import com.multi.vidulum.ingestion_conductor.api.value.TypedCategory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

/**
 * Creates the categories the import will need - as a step of its own, with a reply nobody can ignore.
 *
 * <p><b>This is the defect this module exists to fix, stated as code.</b> In the module being replaced,
 * creating categories is a phase inside {@code start_import} whose failure is swallowed by
 * {@code catch (Exception) { log.warn; processed++; }} - after which every row of that category fails
 * one by one in the next phase, and a failure of phase one is reported as N failures of phase two. The
 * job still ends {@code COMPLETED}, only with a smaller counter.
 *
 * <p>Three rules follow from that, and each has its own test:
 *
 * <ol>
 *   <li><b>The order is checked before anything is created.</b> {@code CashFlow.apply(CategoryCreatedEvent)}
 *       throws when the parent does not exist yet, so {@link CategoryPlan#validated()} runs first and a
 *       plan listing a child before its parent fails having touched nothing.
 *   <li><b>"Already exists" is not a failure.</b> A category the owner made earlier is a category the
 *       import can use; it goes to {@code existed} and the step still succeeds.
 *   <li><b>Any other failure stops the step there.</b> No further {@code createCategory}, no import,
 *       and {@code created} names exactly what really came into being - because compensation reads it.
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProvisionCategoriesService {

    private final CashFlowImportModuleApi cashFlowImportApi;
    private final Clock clock;

    /**
     * @return the reply to send - succeeded with what was created, or failed naming the category that
     *         would not be created
     */
    public StepReply provision(ProvisionCategories instruction) {
        CategoryPlan plan = instruction.plan() == null ? CategoryPlan.empty() : instruction.plan();

        try {
            plan.validated();
        } catch (BusinessException invalidOrder) {
            // Before anything is created, which is the point: a plan that cannot be carried out should
            // cost nothing rather than half a category tree.
            return failed(instruction, invalidOrder.getErrorCode(), invalidOrder.getMessage());
        }

        List<TypedCategory> created = new ArrayList<>();
        List<TypedCategory> existed = new ArrayList<>();

        for (CategoryPlanEntry entry : plan.entries()) {
            try {
                cashFlowImportApi.createCategory(instruction.cashFlowId(), entry.name(), entry.parent(),
                        entry.type(), true);
                created.add(new TypedCategory(entry.name(), entry.type()));
            } catch (CategoryAlreadyExistsException alreadyThere) {
                log.debug("category '{}' was already in cash flow {} - using it",
                        entry.name().name(), instruction.cashFlowId().id());
                existed.add(new TypedCategory(entry.name(), entry.type()));
            } catch (RuntimeException broke) {
                // Stop here. Carrying on is what turns one failure into N, and what makes the import
                // start against a category tree it cannot use.
                log.warn("category '{}' could not be created for cash flow {}: {}",
                        entry.name().name(), instruction.cashFlowId().id(), broke.getMessage());
                return new StepReply(instruction.sessionId(),
                        stepIdOf(instruction), IngestionStep.PROVISION_CATEGORIES, instruction.instructionId(),
                        com.multi.vidulum.ingestion_conductor.api.StepStatus.FAILED, null,
                        new Failure(errorCodeOf(broke),
                                "category '" + entry.name().name() + "' could not be created: "
                                        + broke.getMessage(),
                                retryable(broke), IngestionStep.PROVISION_CATEGORIES),
                        clock.instant());
            }
        }

        return StepReply.succeeded(instruction.sessionId(), stepIdOf(instruction),
                IngestionStep.PROVISION_CATEGORIES, instruction.instructionId(),
                new CategoriesProvisioned(created, existed), clock.instant());
    }

    /**
     * Whether trying again could help.
     *
     * <p>A business refusal has an {@code ErrorCode} and will refuse again; anything else - a lost
     * connection, a write conflict - is worth another attempt. Getting this wrong in either direction
     * costs something real: retrying a refusal burns the attempts budget, and not retrying a blip
     * compensates an import that would have worked.
     */
    private static boolean retryable(RuntimeException broke) {
        return !(broke instanceof BusinessException);
    }

    private static ErrorCode errorCodeOf(RuntimeException broke) {
        return broke instanceof BusinessException business
                ? business.getErrorCode()
                : ErrorCode.INGESTION_STEP_FAILED;
    }

    private StepReply failed(ProvisionCategories instruction, ErrorCode code, String message) {
        return StepReply.failed(instruction.sessionId(), stepIdOf(instruction),
                IngestionStep.PROVISION_CATEGORIES, instruction.instructionId(),
                new Failure(code, message, false, IngestionStep.PROVISION_CATEGORIES),
                clock.instant());
    }

    /**
     * The step id a reply has to carry.
     *
     * <p>Derived the same way the conductor derives it, from the instruction id and the attempt - a worker
     * that invented one would have its reply ignored as belonging to no current step.
     */
    private static String stepIdOf(ProvisionCategories instruction) {
        return instruction.instructionId() + "#" + instruction.attempt();
    }
}
