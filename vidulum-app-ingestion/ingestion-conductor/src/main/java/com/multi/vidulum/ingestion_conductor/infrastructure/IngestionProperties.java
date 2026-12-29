package com.multi.vidulum.ingestion_conductor.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Every knob this family has, named once, with the default written next to it.
 *
 * <p><b>Why a catalogue at all.</b> Before this, one key of the family was named in 247 KB of design -
 * {@code vidulum.ingestion.step.transport} - and everything else was a constant somewhere in the code:
 * three retry attempts here, a five-minute deadline there, fifty rows between progress replies in a
 * third place. A setting nobody can name is a setting nobody can change without a rebuild, and a
 * default nobody wrote down is one that gets guessed at differently in each place that needs it.
 *
 * <p><b>The defaults here are the values the code already used</b>, not new opinions. Where a constant
 * existed, its number moved here unchanged; {@code IngestionPropertiesDefaultsTest} is what keeps the
 * two from drifting apart again, and it fails if a constant and its key disagree.
 *
 * <p><b>Absent from {@code application.yml} on purpose.</b> Boot binds the defaults declared here when
 * a key is missing, so the yml stays a list of what this deployment <i>changes</i> rather than a copy
 * of the catalogue. The lesson behind that is in this repository already: a property nothing set, with
 * {@code matchIfMissing = true} on the HTTP adapter, made the application call its own REST endpoints
 * over loopback - and because every test overrode it, nobody noticed. A default that lives in one place
 * cannot disagree with itself.
 *
 * @see <a href="file:../../../../../../../../../docs/features-backlog/ingestion-conductor-design/04-ingestion-conductor.md">specification 04, the catalogue table</a>
 */
@ConfigurationProperties(prefix = "vidulum.ingestion")
public record IngestionProperties(@DefaultValue Step step,
                                  @DefaultValue Rows rows,
                                  @DefaultValue Session session,
                                  @DefaultValue Policy policy) {

    /**
     * How a step travels and how long it may take.
     *
     * @param transport      {@code in-process} or {@code kafka}; in-process is the default because a
     *                       monolith must not reach itself over a broker to do a method call
     * @param partitions     one is enough and is not a placeholder: every record carries {@code sessionId}
     *                       as its key, so raising this does not reorder a session's own steps
     * @param replicas       one, because a development broker has one node
     * @param retention      how long a step topic keeps a record - the one key S12 left unanswered
     * @param maxAttempts    retries of a retryable failure before the saga compensates
     * @param timeout        after which a step with no reply is considered hung (task W3 acts on it)
     * @param progressEvery  rows between {@code PARTIAL} replies; the UI polls about once a second
     * @param chunkSize      rows per validation instruction, so one statement is several messages
     */
    public record Step(@DefaultValue("in-process") String transport,
                       @DefaultValue("1") int partitions,
                       @DefaultValue("1") short replicas,
                       @DefaultValue("PT168H") Duration retention,
                       @DefaultValue("3") int maxAttempts,
                       @DefaultValue("PT5M") Duration timeout,
                       @DefaultValue("50") int progressEvery,
                       @DefaultValue("100") int chunkSize) {
    }

    /**
     * Staged rows, which are working material rather than a record.
     *
     * @param ttl      after which a row expires. The session's record of it does not - that distinction
     *                 is the point: the rows are how the work was done, the session is what happened
     * @param pageSize rows a worker reads at a time
     */
    public record Rows(@DefaultValue("PT24H") Duration ttl,
                       @DefaultValue("100") int pageSize) {
    }

    /**
     * The process record, which outlives the rows it describes.
     *
     * @param retention      how long a finished session is kept (task W6)
     * @param rollbackWindow after which compensation is refused even in SETUP, because by then the owner
     *                       has treated the import as theirs
     */
    public record Session(@DefaultValue("PT2160H") Duration retention,
                          @DefaultValue("PT1H") Duration rollbackWindow) {
    }

    /**
     * What the owner is asked, and how much is decided without them.
     *
     * <p>The same five numbers {@code AutonomyPolicy.recommended()} carried as literals. They are here
     * rather than there because a threshold is a deployment's opinion, not a domain invariant - the
     * invariants stay in the record's compact constructor, which still refuses a negative
     * {@code maxQuestions} whatever a yml says.
     *
     * @param autoAcceptConfidence   at or above which a suggestion is taken without asking
     * @param askConfidenceFloor     below which a group is not worth asking about and falls back
     * @param askOnlyTopShareOfValue questions cover this share of the open money and no more
     * @param maxQuestions            the ceiling the whole design is measured against - seven
     * @param decisionTtl             after which an unanswered question expires
     */
    public record Policy(@DefaultValue("90") int autoAcceptConfidence,
                         @DefaultValue("50") int askConfidenceFloor,
                         @DefaultValue("0.90") double askOnlyTopShareOfValue,
                         @DefaultValue("7") int maxQuestions,
                         @DefaultValue("PT24H") Duration decisionTtl) {
    }
}
