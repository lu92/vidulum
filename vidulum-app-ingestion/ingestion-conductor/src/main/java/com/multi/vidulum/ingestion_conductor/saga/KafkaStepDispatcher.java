package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.saga.apply_resolution.ApplyResolutionHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.classify_groups.ClassifyGroupsHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.compensate_import.CompensateImportHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.confirm_balance.ConfirmBalanceHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.discard_rows.DiscardRowsHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.forget_learned.ForgetLearnedHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.import_rows.ImportRowsHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.learn_decisions.LearnDecisionsHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.mark_imported.MarkImportedHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.provision_categories.ProvisionCategoriesHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.resolve_categories.ResolveCategoriesHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRowsHandler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.Map;

/**
 * Publishes the instruction to the step's topic.
 *
 * <p><b>Keyed by {@code sessionId}</b>, which is what keeps one session's instructions in order: a
 * partition preserves order within itself, and two sessions have no ordering between them to preserve.
 *
 * <p>The topic comes from the handler interface's {@code TOPIC} constant, so there is <b>no topic
 * name written as a string here</b>. Before this pattern existed in the codebase, a consumer wrote
 * {@code topics = "order_filled"} by hand: the event class was type-checked and the subscription was
 * not, so renaming either would have silenced the consumer without one compile error.
 *
 * <p>What this class deliberately does not do: create the topics, set their partitions and retention,
 * wire the reply listener, or route poison messages to a dead-letter topic. Those are task S12 and
 * task W4; this is the publish half alone, so that the transport switch can be proved to work before
 * a broker is part of the build.
 */
@Slf4j
public class KafkaStepDispatcher implements StepDispatcher {

    public static final String TRANSPORT = "kafka";

    /** Step to topic, read off the sockets rather than retyped. */
    private static final Map<IngestionStep, String> TOPICS = Map.ofEntries(
            Map.entry(IngestionStep.VALIDATE, ValidateRowsHandler.TOPIC),
            Map.entry(IngestionStep.RESOLVE, ResolveCategoriesHandler.TOPIC),
            Map.entry(IngestionStep.CLASSIFY, ClassifyGroupsHandler.TOPIC),
            Map.entry(IngestionStep.LEARN, LearnDecisionsHandler.TOPIC),
            Map.entry(IngestionStep.APPLY_RESOLUTION, ApplyResolutionHandler.TOPIC),
            Map.entry(IngestionStep.PROVISION_CATEGORIES, ProvisionCategoriesHandler.TOPIC),
            Map.entry(IngestionStep.IMPORT, ImportRowsHandler.TOPIC),
            Map.entry(IngestionStep.MARK_IMPORTED, MarkImportedHandler.TOPIC),
            Map.entry(IngestionStep.CONFIRM_BALANCE, ConfirmBalanceHandler.TOPIC),
            Map.entry(IngestionStep.UNIMPORT, CompensateImportHandler.TOPIC),
            Map.entry(IngestionStep.UNLEARN, ForgetLearnedHandler.TOPIC),
            Map.entry(IngestionStep.DISCARD_ROWS, DiscardRowsHandler.TOPIC));

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public KafkaStepDispatcher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Override
    public void dispatch(SagaInstruction instruction) {
        String topic = TOPICS.get(instruction.step());
        if (topic == null) {
            throw new IllegalStateException("no topic for " + instruction.step()
                    + " - PARSE runs in process and the other twelve are mapped above");
        }
        log.debug("publishing {} to {} for session {}", instruction.step(), topic, instruction.sessionId());
        kafkaTemplate.send(topic, instruction.sessionId(), instruction);
    }

    @Override
    public String transport() {
        return TRANSPORT;
    }

    /** Which topic a step travels on - also what task S12 reads to create them. */
    public static String topicOf(IngestionStep step) {
        return TOPICS.get(step);
    }
}
