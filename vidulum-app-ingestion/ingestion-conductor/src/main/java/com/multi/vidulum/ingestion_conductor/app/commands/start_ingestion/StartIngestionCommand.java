package com.multi.vidulum.ingestion_conductor.app.commands.start_ingestion;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.ingestion_conductor.domain.AutonomyPolicy;
import com.multi.vidulum.shared.cqrs.commands.Command;

/**
 * Start an ingestion from these bytes.
 *
 * <p>A CQRS command - in process, handled through the gateway, never leaving the JVM. Not to be
 * confused with a {@code SagaInstruction}, which crosses a topic; the repo holds both meanings of the word
 * and this is the first one.
 *
 * @param owner taken from the JWT by the caller, never from a request body - the convention
 *              {@code /exchange-connection} already follows
 * @param policy null means the recommended one, which is REVIEW_MATERIAL until the cash flow contract
 *               gains {@code recategorize} (task X1)
 */
public record StartIngestionCommand(
        CashFlowId cashFlowId,
        UserId owner,
        byte[] csv,
        String fileName,
        String transformationId,
        AutonomyPolicy policy) implements Command {
}
