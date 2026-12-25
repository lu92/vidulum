package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.ingestion_conductor.api.Failure;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;

import java.util.List;

/**
 * What the saga decided to do next. Six answers, and no seventh.
 *
 * <p>Sealed so the caller's handling is an exhaustive {@code switch} the compiler checks. That matters
 * more here than usual: the module this replaces keeps three parallel state machines and they diverge
 * precisely in the combinations nobody wrote down.
 */
public sealed interface NextAction {

    /** Ask a worker to do the next step. A retry is this too, with the same instructionId. */
    record Dispatch(SagaInstruction instruction) implements NextAction {
        public Dispatch {
            java.util.Objects.requireNonNull(instruction,
                    "a dispatch without an instruction decides nothing");
        }
    }

    /**
     * Stop and ask the owner - the only action whose exit may be a clock rather than an answer.
     *
     * @param autoResolved groups that were <b>not</b> asked about, each with the reason. Carried
     *                     alongside the questions rather than left implicit, because "we asked about
     *                     5 of 8 and here is why not the other 3" is a fact about this import that
     *                     nothing else records
     */
    record Ask(List<DecisionRequest> requests, List<AutoResolved> autoResolved) implements NextAction {
        public Ask {
            requests = requests == null ? List.of() : List.copyOf(requests);
            autoResolved = autoResolved == null ? List.of() : List.copyOf(autoResolved);
        }
    }

    /** The session is over. */
    record Finish(IngestionPhase terminalPhase) implements NextAction {
        public Finish {
            if (terminalPhase == null || !terminalPhase.isTerminal()) {
                throw new IllegalArgumentException(terminalPhase + " is not an ending");
            }
        }
    }

    /**
     * Undo what was done, in order.
     *
     * <p>UNIMPORT, then UNLEARN, then DISCARD_ROWS - the chain is dispatched one at a time, each after
     * the previous replies, because undoing the import before forgetting what it taught would leave a
     * pattern learned from an import that no longer exists.
     */
    record Compensate(List<SagaInstruction> chain, Failure cause) implements NextAction {
        public Compensate {
            chain = chain == null ? List.of() : List.copyOf(chain);
        }

        public java.util.Optional<SagaInstruction> first() {
            return chain.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(chain.getFirst());
        }
    }

    /** It cannot continue and undoing is somebody else's decision. */
    record Fail(Failure failure) implements NextAction {
        public Fail {
            java.util.Objects.requireNonNull(failure, "a failure without a reason tells nobody anything");
        }
    }

    /**
     * Nothing to do with this reply.
     *
     * <p>Three situations, and the reason says which: a duplicate reply, a reply for a step that is no
     * longer current, and progress on a step that is still running. All three must be harmless rather
     * than exceptional - a broker redelivers, and a recovery can race a late answer.
     */
    record Ignore(String reason) implements NextAction {
    }
}
