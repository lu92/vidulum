package com.multi.vidulum.ingestion_conductor.domain;

import com.multi.vidulum.ingestion_conductor.api.value.Option;

import java.time.Instant;
import java.util.List;

/**
 * One question and what became of it - asked, answered, or settled by the clock.
 *
 * <p>Kept whether or not a person answered, because "the owner was asked seven things and answered
 * five" is a fact about this import that nothing else records. {@code autoResolved} says which of the
 * three reasons applied when nobody did.
 *
 * @param autoResolveAt when the recommendation takes over. <b>Not a deletion:</b> in the module this
 *                      replaces the TTL removes the session and its rows, so an owner who did not
 *                      answer within 24 hours loses the upload and pays the model again
 */
public record DecisionRecord(
        String decisionId,
        DecisionKind kind,
        String groupKey,
        List<Option> options,
        Option recommended,
        Instant askedAt,
        Instant autoResolveAt,
        Option answer,
        String answeredBy,
        Instant answeredAt,
        AutoResolveReason autoResolved,
        /** What share of the statement's value this question covered - the honesty of S16. */
        double valueCovered) {

    public DecisionRecord {
        options = options == null ? List.of() : List.copyOf(options);
    }

    public boolean isOpen() {
        return answer == null && autoResolved == null;
    }

    public boolean isDue(Instant now) {
        return isOpen() && autoResolveAt != null && !now.isBefore(autoResolveAt);
    }

    public DecisionRecord answeredWith(Option chosen, String by, Instant at) {
        return new DecisionRecord(decisionId, kind, groupKey, options, recommended, askedAt,
                autoResolveAt, chosen, by, at, null, valueCovered);
    }

    public DecisionRecord autoResolvedBecause(AutoResolveReason reason) {
        return new DecisionRecord(decisionId, kind, groupKey, options, recommended, askedAt,
                autoResolveAt, recommended, null, null, reason, valueCovered);
    }
}
