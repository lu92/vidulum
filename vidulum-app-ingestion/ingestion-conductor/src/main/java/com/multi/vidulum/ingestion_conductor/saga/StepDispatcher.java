package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;

/**
 * How a step instruction reaches the worker that answers it.
 *
 * <p>One interface, two implementations, and <b>the local one is what you get by not configuring
 * anything</b>:
 *
 * <pre>
 * vidulum.ingestion.step.transport = in-process   (the default)
 *                                  | kafka
 * </pre>
 *
 * <p><b>Why the default is local, and why that is not a preference.</b> This application already shipped
 * a remote implementation with {@code matchIfMissing = true} on a property nothing set - the ingestion
 * port's {@code vidulum.cashflow-service.enabled} - and the result was that it created categories by
 * calling its own REST endpoints over loopback, once per category, inside one JVM. Every integration
 * test set the flag to false and substituted a double, which is why nobody noticed for a long time.
 * The rule that came out of it: <b>default to the local path, opt in to the remote one.</b>
 *
 * <p>The practical consequence is that every component test of this family walks the whole saga with
 * no broker and no Docker, and {@code shouldRunTheWholeFlowWithInProcessTransport} (task T9) is what
 * keeps the two honest with each other.
 */
public interface StepDispatcher {

    /** Hand the instruction to whoever answers that step. Returns once it is accepted, not once it is done. */
    void dispatch(SagaInstruction instruction);

    /** Which transport this is, for the session view and for tests that need to know. */
    String transport();
}
