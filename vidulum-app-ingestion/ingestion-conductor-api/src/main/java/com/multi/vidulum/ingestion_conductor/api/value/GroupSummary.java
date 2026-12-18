package com.multi.vidulum.ingestion_conductor.api.value;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_canonical.GroupKey;

import java.util.List;

/**
 * A group as the conductor and the owner see it: the unit of both work and decision.
 *
 * <p>Thirty-eight of these where there are 402 rows, which is the whole reason at most seven
 * questions can cover a statement.
 *
 * @param samples at most three transaction names, so a person deciding has something concrete to
 *                look at rather than a key
 * @param valueShare {@code |total|} over the sum of all groups' {@code |total|} - the input to the
 *                   materiality filter, and the number that decides which groups are worth asking
 *                   about at all. Across one statement's groups these sum to 1.
 */
public record GroupSummary(
        GroupKey key,
        Type type,
        int rowCount,
        Money total,
        List<String> samples,
        String merchant,
        String bankCategory,
        String classificationWord,
        boolean selfTransfer,
        double valueShare) {

    public GroupSummary {
        samples = samples == null ? List.of() : List.copyOf(samples);
    }
}
