package com.multi.vidulum.ingestion_conductor.infrastructure;

import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.StepReplyPublisher;
import com.multi.vidulum.ingestion_conductor.app.commands.record_step_reply.RecordStepReplyCommand;
import com.multi.vidulum.ingestion_conductor.app.commands.record_step_reply.RecordStepReplyCommandHandler;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;

/**
 * How a worker's reply gets back to the conductor.
 *
 * <p>The same property and the same placement of {@code matchIfMissing} as
 * {@link StepTransportConfig}: on the local path, never the remote one. Two halves of one switch, so
 * a deployment cannot end up dispatching over Kafka and replying in process.
 */
@Configuration
public class StepReplyTransportConfig {

    /**
     * Hands the reply straight to the booking logic.
     *
     * <p>This is also <b>why the implementations live here rather than in each worker</b>: calling the
     * booking handler means knowing the conductor, and a worker that knew the conductor would be an
     * edge the family's Maven boundaries exist to prevent. The worker holds the interface; the
     * conductor supplies the bean.
     */
    @Bean
    @ConditionalOnProperty(name = StepTransportConfig.TRANSPORT_PROPERTY, havingValue = "in-process",
            matchIfMissing = true)
    StepReplyPublisher inProcessStepReplyPublisher(RecordStepReplyCommandHandler bookings) {
        return reply -> bookings.handle(new RecordStepReplyCommand(reply));
    }

    /** Keyed by session, like the instructions, so one session's replies keep their order. */
    @Bean
    @ConditionalOnProperty(name = StepTransportConfig.TRANSPORT_PROPERTY, havingValue = "kafka")
    StepReplyPublisher kafkaStepReplyPublisher(
            @Qualifier("ingestionStepKafkaTemplate") KafkaTemplate<String, Object> kafkaTemplate) {
        return reply -> kafkaTemplate.send(StepReply.TOPIC, reply.sessionId(), reply);
    }
}
