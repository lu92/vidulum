package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_conductor.api.value.Option;

import java.time.Instant;
import java.util.List;

/**
 * One question for the owner, about one group.
 *
 * <p>Everything a person needs to answer without leaving the screen: how many rows, how much money,
 * three example names, the options, and which of them we recommend.
 *
 * @param valueCovered this group's share of the statement's value - shown so the owner can see that
 *                     seven questions covered 61% and not "everything", which is the honesty task S16
 *                     exists for
 * @param autoResolveAt when the recommendation takes over if nobody answers. <b>Not a deletion:</b> in
 *                      the module this replaces the TTL removes the session and its rows, so an owner
 *                      who did not answer within 24 hours loses the upload and pays the model a second
 *                      time. Computed here because the saga owns the decision, so it owns its deadline
 */
public record DecisionRequest(
        String decisionId,
        String groupKey,
        int rowCount,
        Money total,
        List<String> samples,
        List<Option> options,
        Option recommended,
        double valueCovered,
        Instant autoResolveAt) {

    public DecisionRequest {
        samples = samples == null ? List.of() : List.copyOf(samples);
        options = options == null ? List.of() : List.copyOf(options);
    }
}
