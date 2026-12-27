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
 * <h2>Why it carries what the group <i>is</i>, not only its key</h2>
 *
 * <p>{@code merchant}, {@code bankCategory}, {@code classificationWord} and {@code selfTransfer} were
 * not here, and {@code SagaInstructions.summaryOf} filled them with {@code null, null, null, false}
 * when rebuilding a {@link com.multi.vidulum.ingestion_conductor.api.value.GroupSummary} to send to a
 * worker. <b>Z4 found what that costs:</b> the category resolver decides from exactly those fields -
 * self-transfer, then the bank's own category, then the classification word - so every one of 22
 * groups fell through to the last resort and the whole statement came in as {@code Uncategorized},
 * while the fixture had a bank category on 402 rows out of 402.
 *
 * <p>The alternative was to parse them back out of the key, which spells them -
 * {@code MERCHANT|merchant|bankCategory|TYPE}. Rejected: {@link
 * com.multi.vidulum.ingestion_canonical.GroupKey} <b>sanitises</b> the separator out of a component
 * precisely so a merchant name cannot forge the key's structure, and parsing the key back would undo
 * that protection - two merchants whose names differ only in a {@code |} would read as one.
 *
 * @param merchant           who the counterparty is, when the row had one. Null for a fee or a
 *                           self-transfer, which have none <i>in principle</i>
 * @param bankCategory       the bank's own word for these rows - never blank, because
 *                           {@code effectiveBankCategory()} answers {@code "Uncategorized"} rather
 *                           than nothing
 * @param classificationWord what the adapter made of the row, as text. {@code "UNKNOWN"} is a real
 *                           answer here, not a missing one
 * @param selfTransfer       what staging concluded by comparing the counterparty against the owner's
 *                           own accounts - a fact no other module can establish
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
        String merchant,
        String bankCategory,
        String classificationWord,
        boolean selfTransfer,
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
        return new GroupRecord(groupKey, type, rowCount, total, samples, valueShare, merchant,
                bankCategory, classificationWord, selfTransfer, settled, suggestion, decisionId);
    }

    /**
     * The group as a worker is shown it.
     *
     * <p>Here rather than in {@code SagaInstructions} because every field of the summary is a field of
     * the record, and a mapping written anywhere else is a list of arguments somebody has to keep in
     * the right order. That is how four of them became {@code null} in the first place.
     */
    public com.multi.vidulum.ingestion_conductor.api.value.GroupSummary asSummary() {
        return new com.multi.vidulum.ingestion_conductor.api.value.GroupSummary(
                new com.multi.vidulum.ingestion_canonical.GroupKey(groupKey), type, rowCount, total,
                samples, merchant, bankCategory, classificationWord, selfTransfer, valueShare);
    }
}
