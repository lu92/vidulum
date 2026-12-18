package com.multi.vidulum.ingestion_conductor.api.handler;

import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.shared.module.ModuleEventHandler;

/**
 * The socket the conductor itself plugs into - the one that points the other way.
 *
 * <p>Every other handler in this package is a worker's: the conductor declares it and somebody else
 * implements it. This one is the conductor's own, because the replies all come back to it. The
 * interface exists anyway rather than a bare {@code @KafkaListener}, for the reason the architecture
 * rule names: a topic written as a string is type-checked nowhere, so renaming it would silence the
 * consumer without one compile error.
 *
 * <p><b>One topic for thirteen outcomes</b>, because what the conductor does with a reply is the same
 * whichever step produced it: match it to a step record, ignore it if stale, decide what comes next.
 */
public interface StepReplyHandler extends ModuleEventHandler {

    String TOPIC = StepReply.TOPIC;
    String CONTAINER_FACTORY = "ingestionReplyContainerFactory";

    void onStepReply(StepReply reply);
}
