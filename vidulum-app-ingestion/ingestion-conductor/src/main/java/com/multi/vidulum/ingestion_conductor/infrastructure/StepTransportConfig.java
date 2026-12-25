package com.multi.vidulum.ingestion_conductor.infrastructure;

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
import com.multi.vidulum.ingestion_conductor.saga.InProcessStepDispatcher;
import com.multi.vidulum.ingestion_conductor.saga.IngestionSaga;
import com.multi.vidulum.ingestion_conductor.saga.KafkaStepDispatcher;
import com.multi.vidulum.ingestion_conductor.saga.StepDispatcher;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;

/**
 * Which transport the steps travel on.
 *
 * <p>One property, two values, and the whole point is that nothing but the wiring changes between them:
 *
 * <pre>
 * vidulum.ingestion.step.transport = in-process   # the value you get by not setting it
 *                                  | kafka        # what production sets
 * </pre>
 *
 * <p><b>{@code matchIfMissing} sits on the local implementation, never on the remote one</b>, and that
 * placement is the lesson rather than a detail. The ingestion port this family replaces had it on a
 * remote HTTP implementation keyed to a property nothing set, so the application created categories by
 * calling its own REST endpoints over loopback inside one JVM - and every integration test turned it
 * off and substituted a double, which is exactly why it survived so long.
 *
 * <p>The same arrangement as {@code CashFlowModuleApiConfig}, down to the property shape, so a reader
 * who knows one knows the other.
 */
@Configuration
public class StepTransportConfig {

    public static final String TRANSPORT_PROPERTY = "vidulum.ingestion.step.transport";

    /**
     * The default: call the worker's handler in this thread.
     *
     * <p>Component tests of the whole saga therefore need no broker and no Docker - the property that
     * made {@code vidulum-cashflow} able to run 96 tests in five seconds.
     */
    @Bean
    @ConditionalOnProperty(name = TRANSPORT_PROPERTY, havingValue = InProcessStepDispatcher.TRANSPORT,
            matchIfMissing = true)
    StepDispatcher inProcessStepDispatcher(
            ObjectProvider<ValidateRowsHandler> validate,
            ObjectProvider<ResolveCategoriesHandler> resolve,
            ObjectProvider<ClassifyGroupsHandler> classify,
            ObjectProvider<LearnDecisionsHandler> learn,
            ObjectProvider<ApplyResolutionHandler> applyResolution,
            ObjectProvider<ProvisionCategoriesHandler> provision,
            ObjectProvider<ImportRowsHandler> importRows,
            ObjectProvider<MarkImportedHandler> markImported,
            ObjectProvider<ConfirmBalanceHandler> confirmBalance,
            ObjectProvider<CompensateImportHandler> compensateImport,
            ObjectProvider<ForgetLearnedHandler> forgetLearned,
            ObjectProvider<DiscardRowsHandler> discardRows) {
        return new InProcessStepDispatcher(validate, resolve, classify, learn, applyResolution,
                provision, importRows, markImported, confirmBalance, compensateImport, forgetLearned,
                discardRows);
    }

    /**
     * What production sets. Topics and partitions come from {@link IngestionKafkaConfig}; the DLQ is W4.
     *
     * <p>The template is asked for <b>by name</b>: an application with several modules has several
     * {@code KafkaTemplate}s, and {@code <String, Object>} is the one shape that would match any of
     * them by type.
     */
    @Bean
    @ConditionalOnProperty(name = TRANSPORT_PROPERTY, havingValue = KafkaStepDispatcher.TRANSPORT)
    StepDispatcher kafkaStepDispatcher(
            @Qualifier("ingestionStepKafkaTemplate") KafkaTemplate<String, Object> kafkaTemplate) {
        return new KafkaStepDispatcher(kafkaTemplate);
    }

    /** The saga has no state and no collaborators worth configuring - one instance is enough. */
    @Bean
    IngestionSaga ingestionSaga() {
        return new IngestionSaga();
    }
}
