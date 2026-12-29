package com.multi.vidulum.ingestion_conductor.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * The settings of this family that are real, with the default each one falls back to.
 *
 * <p><b>Why a catalogue at all.</b> Before K13 exactly one key of this family was named anywhere -
 * {@code vidulum.ingestion.step.transport} - and everything else was a constant somewhere in the code:
 * three retry attempts here, a five-minute deadline there, fifty rows between progress replies in a
 * third place. A setting nobody can name is a setting nobody can change without a rebuild, and a default
 * nobody wrote down is one that gets guessed at differently in each place that needs it.
 *
 * <p><b>The defaults are the values the code already used</b>, not new opinions. Where a constant
 * existed, its number moved here unchanged, and {@code IngestionPropertiesDefaultsTest} is what stops
 * the two drifting apart again - it fails when a constant and its key disagree.
 *
 * <h2>Three places hold these numbers, and all three are checked</h2>
 *
 * <p>{@code @DefaultValue} here, inline in the {@code @Value} placeholders of the classes that read
 * their own keys, and {@code application.yml}. That is more duplication than anyone wants, and each copy
 * earns its place for a different reason: the record so Boot has something to bind and tests have
 * something to compare, the placeholders because the reading class is in another module, and the yml
 * because <b>a setting an operator cannot see is a setting nobody tunes</b>. The repository says the same
 * thing two blocks above the ingestion section - {@code valuation.currency: USD} carries the comment
 * "stated here rather than defaulted deep in a client".
 *
 * <p>Three tests keep the three honest: {@code IngestionPropertiesDefaultsTest} (record against the
 * code's constants), {@code ConfigurationDefaultsAgreeTest} (record against the inline placeholders) and
 * {@code IngestionYamlMatchesTheCatalogueTest} (record against the yml). Without them the application
 * would do what one copy says while every test asserted another, which is silent.
 *
 * <p><b>The yml is the visible catalogue; this record is the safety net.</b> A deployment that deletes
 * the whole {@code vidulum.ingestion} block still starts. Which is also the one thing to be careful
 * about: a property nothing sets, with {@code matchIfMissing = true} on an HTTP adapter, once had this
 * application creating categories through its own REST endpoints over loopback - and because every test
 * overrode it, nobody noticed. <b>Default to the local path; opt in to the broker.</b>
 *
 * <h2>Only keys that do something are declared here</h2>
 *
 * <p>A rule, not a coincidence. The first version of this record declared seventeen, <b>ten of which
 * nothing read</b> - including a {@code progressEvery} sitting beside the
 * {@code SagaInstructions.DEFAULT_PROGRESS_EVERY} that was the number actually used. A declared property
 * nobody reads is not documentation; it is a knob that turns nothing, and it is worse than an absent one
 * because somebody sets it and watches for an effect. The keys this family will grow into are named in
 * specification 04's table beside the task that makes each real - naming them in Java as well would be
 * promising twice and delivering once.
 *
 * <p>Seven fields, for two reasons. Three - {@code maxAttempts}, {@code timeout} and
 * {@code rollbackWindow} - are read by {@code IngestionConductorConfig} when it builds the saga. The
 * other four are read by the classes that own those keys through {@code @Value}; their presence here is
 * the declaration those inline defaults are compared against.
 *
 * @see <a href="file:../../../../../../../../../docs/features-backlog/ingestion-conductor-design/04-ingestion-conductor.md">specification 04, the catalogue table and the five keys still pending</a>
 */
@ConfigurationProperties(prefix = "vidulum.ingestion")
public record IngestionProperties(@DefaultValue Step step,
                                  @DefaultValue Rows rows,
                                  @DefaultValue Session session) {

    /**
     * How a step travels and how long it may take.
     *
     * @param transport      {@code in-process} or {@code kafka}; in-process is the default because a
     *                       monolith must not reach itself over a broker to do a method call
     * @param partitions     one is enough and is not a placeholder: every record carries {@code sessionId}
     *                       as its key, so raising this does not reorder a session's own steps
     * @param replicas       one, because a development broker has one node
     * @param maxAttempts    retries of a retryable failure before the saga compensates
     * @param timeout        after which a step with no reply is considered hung (task W3 acts on it)
     */
    public record Step(@DefaultValue("in-process") String transport,
                       @DefaultValue("1") int partitions,
                       @DefaultValue("1") short replicas,
                       @DefaultValue("3") int maxAttempts,
                       @DefaultValue("PT5M") Duration timeout) {
    }

    /**
     * Staged rows, which are working material rather than a record.
     *
     * @param ttl      after which a row expires. The session's record of it does not - that distinction
     *                 is the point: the rows are how the work was done, the session is what happened
     */
    public record Rows(@DefaultValue("PT24H") Duration ttl) {
    }

    /**
     * The process record, which outlives the rows it describes.
     *
     * @param rollbackWindow after which compensation is refused even in SETUP, because by then the owner
     *                       has treated the import as theirs
     */
    public record Session(@DefaultValue("PT1H") Duration rollbackWindow) {
    }
}
