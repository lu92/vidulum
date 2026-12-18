package com.multi.vidulum.ingestion_conductor.infrastructure;

import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.handler.StepReplyHandler;
import com.multi.vidulum.ingestion_conductor.app.commands.record_step_reply.RecordStepReplyCommand;
import com.multi.vidulum.ingestion_conductor.app.commands.record_step_reply.RecordStepReplyCommandHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Takes replies off the topic and hands them to the booking logic.
 *
 * <p><b>Implements {@link StepReplyHandler} rather than carrying a topic string</b>, which is the
 * family's architecture rule: a topic written inline is type-checked nowhere, so renaming it would
 * silence the consumer without one compile error. The constants come from the socket.
 *
 * <p>A thin adapter on purpose - everything it could get wrong is in the command handler, which a
 * component test exercises without a broker. Present only when the transport is Kafka; with the local
 * transport a worker's reply reaches the same command handler by a direct call, which is what lets
 * the whole saga be tested with no Docker.
 *
 * <p>What it deliberately does not do: route a poison message to a dead-letter topic. A message that
 * cannot be deserialised at all never reaches this method, and handling that is task W4 -
 * {@code DefaultErrorHandler} plus {@code <topic>.dlt}. Until then an unparseable reply would be
 * retried by the container, which is the behaviour this family exists to replace, so W4 is a
 * precondition of running on Kafka in earnest rather than an improvement to it.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = StepTransportConfig.TRANSPORT_PROPERTY, havingValue = "kafka")
public class StepReplyListener implements StepReplyHandler {

    private final RecordStepReplyCommandHandler bookings;

    @Override
    @KafkaListener(topics = TOPIC, containerFactory = CONTAINER_FACTORY, groupId = "ingestion-conductor")
    public void onStepReply(StepReply reply) {
        log.debug("reply {} for session {} on step {}", reply.status(), reply.sessionId(), reply.step());
        bookings.handle(new RecordStepReplyCommand(reply));
    }
}
