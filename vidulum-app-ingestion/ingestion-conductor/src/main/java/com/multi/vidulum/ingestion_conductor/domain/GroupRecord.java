package com.multi.vidulum.ingestion_conductor.domain;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.api.value.Suggestion;

import java.util.List;

/**
 * A group as the session remembers it: the unit of work and of decision.
 *
 * <p>Groups live in the session and rows do not. Thirty-eight of these fit a document; 402 rows plus
 * their decision history is a document that grows without bound, and MongoDB gives no uniqueness
 * inside one document's array - the lesson {@code CashFlow.findImported} already taught this codebase.
 *
 * @param resolution null until something settles it - and <b>that is what "unresolved" means here</b>,
 *                   a property of the group rather than a fault of its rows
 * @param decisionId null when nobody was asked, which is most groups
 */
public record GroupRecord(
        String groupKey,
        Type type,
        int rowCount,
        Money total,
        List<String> samples,
        double valueShare,
        Resolution resolution,
        Suggestion suggestion,
        String decisionId) {

    public GroupRecord {
        samples = samples == null ? List.of() : List.copyOf(samples);
    }

    public boolean isResolved() {
        return resolution != null;
    }

    public GroupRecord resolvedWith(Resolution settled) {
        return new GroupRecord(groupKey, type, rowCount, total, samples, valueShare, settled,
                suggestion, decisionId);
    }
}
