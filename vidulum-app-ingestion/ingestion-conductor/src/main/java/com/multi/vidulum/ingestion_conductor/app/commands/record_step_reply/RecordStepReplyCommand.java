package com.multi.vidulum.ingestion_conductor.app.commands.record_step_reply;

import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.shared.cqrs.commands.Command;

/**
 * Book a worker's answer and act on it.
 *
 * <p>A CQRS command, in process. The {@link StepReply} inside it is the thing that crossed a topic;
 * this is what the listener turns it into so that the booking logic has one entry point whether the
 * transport was Kafka or a direct call.
 */
public record RecordStepReplyCommand(StepReply reply) implements Command {
}
