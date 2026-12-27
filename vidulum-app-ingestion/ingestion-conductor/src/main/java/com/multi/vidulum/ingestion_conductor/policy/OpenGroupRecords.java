package com.multi.vidulum.ingestion_conductor.policy;

import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.domain.GroupRecord;

import java.util.List;

/**
 * What {@link MaterialityFilter} is given to judge: the groups a resolve pass reported still open.
 *
 * <p>Lived in {@code IngestionSaga} as a private helper with a single caller, which is where it did
 * not belong. It is not a saga helper but <b>the shape of the filter's input</b>, and the choice it
 * makes is a policy choice rather than a conversion:
 *
 * <ul>
 *   <li>when the session has recorded its groups, those records are the answer - they carry the
 *       resolution and the decision id a reply summary never has;
 *   <li>when it has not, the reply's own summaries are rebuilt into records, because <b>a session
 *       that has not recorded its groups still has to be answerable</b>.
 * </ul>
 *
 * <p>That second branch decides what the filter sees, and while it sat in the saga, the file holding
 * the filter said nothing about it. Reaching it takes a session whose stored groups do not match the
 * keys in the reply - recovery after retention, or keys that drifted between passes - which is to say
 * it is defensive rather than ordinary. Finding that out used to mean reading
 * {@code RecordStepReplyCommandHandler} to learn that {@code saga.next()} runs before {@code absorb()}.
 *
 * <p>Takes the recorded groups rather than the session on purpose: {@code policy} knows
 * {@link GroupRecord} and {@link com.multi.vidulum.ingestion_conductor.domain.AutonomyPolicy} already,
 * and it should not learn {@code IngestionSessionEntity} - a class carrying {@code @Document} and
 * {@code @Version}. One argument more at the call site buys a package that knows nothing about Mongo.
 */
public final class OpenGroupRecords {

    private OpenGroupRecords() {
    }

    public static List<GroupRecord> of(List<GroupRecord> recorded, List<GroupSummary> open) {
        if (open == null || open.isEmpty()) {
            return List.of();
        }
        List<String> openKeys = open.stream().map(summary -> summary.key().value()).toList();
        List<GroupRecord> known = recorded == null ? List.of() : recorded.stream()
                .filter(group -> openKeys.contains(group.groupKey()))
                .toList();
        if (!known.isEmpty()) {
            return known;
        }
        return open.stream()
                .map(summary -> new GroupRecord(summary.key().value(), summary.type(),
                        summary.rowCount(), summary.total(), summary.samples(), summary.valueShare(),
                        summary.merchant(), summary.bankCategory(), summary.classificationWord(),
                        summary.selfTransfer(), null, null, null))
                .toList();
    }
}
