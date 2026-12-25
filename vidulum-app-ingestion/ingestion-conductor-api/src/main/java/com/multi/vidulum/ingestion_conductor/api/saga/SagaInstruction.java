package com.multi.vidulum.ingestion_conductor.api.saga;

import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.shared.ddd.event.IntegrationEvent;

/**
 * One thing the conductor tells a worker to do.
 *
 * <h2>Why not {@code Command}</h2>
 *
 * <p>Because this repository already has one, and it means something else: {@code Command} from
 * {@code shared.cqrs} is an in-process message handled through the {@code CommandGateway}, and 181
 * files use it. A type called {@code StepCommand} living next to {@code RecordStepReplyCommand} made
 * two different mechanics look like one.
 *
 * <p>The frameworks that solve orchestration did not hit this, because none of them carries a second
 * {@code Command}: <b>Eventuate Tram</b> names its messages {@code ReserveCreditCommand} and has no
 * CQRS command to collide with; <b>MassTransit</b> has an open discussion titled "Confusing
 * nomenclature around Commands and Events (and Sagas)" and its own answer is that a state machine
 * "only has events"; <b>Temporal</b> sidestepped the word entirely and calls these activities. This
 * type follows Temporal's move - change the vocabulary rather than qualify the clash.
 *
 * <h2>Why the implementations have no suffix</h2>
 *
 * <p>They are named in the imperative - {@code ValidateRows}, {@code ImportRows},
 * {@code ProvisionCategories} - and their outcomes in the past participle - {@code RowsValidated},
 * {@code RowsImported}, {@code CategoriesProvisioned}. That pairing is the convention three
 * independent frameworks give for telling "do this" from "this happened", and it means the grammar
 * carries what a suffix would otherwise have to:
 *
 * <pre>
 * ValidateRows         →  RowsValidated
 * ProvisionCategories  →  CategoriesProvisioned
 * ConfirmBalance       →  BalanceConfirmed
 * </pre>
 *
 * <h2>The three common fields are mechanism, not metadata</h2>
 *
 * <ul>
 *   <li>{@link #sessionId()} is the partition key, so one session's instructions keep their order.
 *   <li>{@link #instructionId()} <b>stays the same across retries</b> - that is what lets a worker
 *       recognise a repeat and the conductor ignore a duplicate reply.
 *   <li>{@link #attempt()} is how the saga knows when it has tried enough.
 * </ul>
 *
 * <p>Each instruction sits in a package with the socket that answers it - {@code saga.validate_rows}
 * holds {@code ValidateRows} and {@code ValidateRowsHandler} - the same arrangement cashflow's
 * {@code app/commands/<use case>/} packages use.
 */
public interface SagaInstruction extends IntegrationEvent {

    String sessionId();

    /** The same across every attempt of this step - that is what makes retrying safe. */
    String instructionId();

    int attempt();

    IngestionStep step();
}
