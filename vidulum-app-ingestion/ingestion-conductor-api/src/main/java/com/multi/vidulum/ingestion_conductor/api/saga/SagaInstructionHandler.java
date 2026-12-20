package com.multi.vidulum.ingestion_conductor.api.saga;

import com.multi.vidulum.shared.module.ModuleEventHandler;

/**
 * A socket a worker fills to answer one kind of {@link SagaInstruction}.
 *
 * <p>Marks the twelve sockets the conductor dispatches to, so "what does the saga send work to"
 * is one {@code Ctrl+H} rather than a guess from package names. It carries no method of its own:
 * each socket names its own - {@code onValidateRows}, {@code onImportRows} - because a named method
 * is what makes a worker's listener readable at the place it is implemented, and a generic
 * {@code handle(T)} would take that away for nothing.
 *
 * <p>Deliberately <b>not</b> implemented by {@code StepReplyHandler}. That one points the other way:
 * twelve sockets are workers accepting instructions, and that one is the conductor accepting
 * answers. One marker for both would have made the direction of the arrow unreadable.
 *
 * <p>Sitting under {@link ModuleEventHandler} keeps it inside the repository's existing contract
 * vocabulary, which is what {@code ModuleBoundariesArchTest} keys on.
 */
public interface SagaInstructionHandler extends ModuleEventHandler {
}
