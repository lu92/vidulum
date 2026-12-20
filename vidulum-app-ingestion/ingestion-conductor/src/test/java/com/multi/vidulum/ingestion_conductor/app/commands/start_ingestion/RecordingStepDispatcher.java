package com.multi.vidulum.ingestion_conductor.app.commands.start_ingestion;

import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.saga.StepDispatcher;

import java.util.ArrayList;
import java.util.List;

/** Keeps what it was asked to send, so a test can read the commands instead of a broker. */
class RecordingStepDispatcher implements StepDispatcher {

    private final List<SagaInstruction> dispatched = new ArrayList<>();

    @Override
    public void dispatch(SagaInstruction command) {
        dispatched.add(command);
    }

    @Override
    public String transport() {
        return "recording";
    }

    List<SagaInstruction> dispatched() {
        return List.copyOf(dispatched);
    }
}
