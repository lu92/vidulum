package com.multi.vidulum.ingestion_conductor.api;

/**
 * How a worker answers.
 *
 * <p>The mirror of the dispatcher, and the reason a worker needs no knowledge of who is listening: it
 * builds a {@link StepReply} and hands it over. Whether that becomes a record on
 * {@code ingestion.reply} or a direct call into the conductor is the transport's business, chosen by
 * the same {@code vidulum.ingestion.step.transport} property - and the local one is what you get by
 * not configuring anything, so a component test of a worker needs no broker.
 *
 * <p><b>Declared here rather than in each worker</b>, because the protocol owns both directions. The
 * implementations live with the conductor, which is the only module that may know how a reply gets
 * home; a worker depending on this interface acquires no edge to it.
 */
public interface StepReplyPublisher {

    void publish(StepReply reply);
}
