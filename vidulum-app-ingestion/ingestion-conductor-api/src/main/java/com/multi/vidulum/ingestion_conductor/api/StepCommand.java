package com.multi.vidulum.ingestion_conductor.api;

import com.multi.vidulum.shared.ddd.event.IntegrationEvent;

/**
 * Every command the conductor sends a worker.
 *
 * <p>The three common fields are the mechanism of idempotency and recovery, not metadata:
 * {@link #sessionId()} is the partition key, so one session's commands keep their order;
 * {@link #commandId()} <b>stays the same across retries</b>, which is what lets a worker recognise a
 * repeat and the conductor ignore a duplicate reply; {@link #attempt()} is how the saga knows when it
 * has tried enough.
 *
 * <p>Note what this is not: a {@code Command} in the CQRS sense. Those are in-process, handled by a
 * {@code CommandHandler} through the {@code CommandGateway}, and never leave the JVM. These cross a
 * topic. The repo holds both meanings, which is why a worker's internal CQRS command for the same
 * step is suffixed {@code CqrsCommand}.
 */
public interface StepCommand extends IntegrationEvent {

    String sessionId();

    /** The same across every attempt of this step - that is what makes retrying safe. */
    String commandId();

    int attempt();

    IngestionStep step();
}
