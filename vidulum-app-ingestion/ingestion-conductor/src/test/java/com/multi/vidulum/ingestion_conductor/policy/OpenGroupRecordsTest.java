package com.multi.vidulum.ingestion_conductor.policy;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import com.multi.vidulum.ingestion_conductor.domain.GroupRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Both branches, because which one answers decides what the filter sees.
 *
 * <p>While this was a private helper in {@code IngestionSaga} it was covered only through whole-saga
 * tests, where the fallback branch never fired - the sessions there had always recorded their groups.
 */
@DisplayName("The groups put to the owner come from the session, or from the reply when it has none")
class OpenGroupRecordsTest {

    private static final GroupKey ZABKA = new GroupKey("MERCHANT|ŻABKA|Zakupy kartą|OUTFLOW");
    private static final GroupKey ORLEN = new GroupKey("MERCHANT|ORLEN|Paliwo|OUTFLOW");

    /** The session's own record wins: it carries a resolution a reply summary cannot express. */
    @Test
    void aRecordedGroupIsPreferredToTheReplySummary() {
        GroupRecord recorded = recorded(ZABKA, resolution());

        List<GroupRecord> answer = OpenGroupRecords.of(List.of(recorded), List.of(summary(ZABKA, 0.4)));

        assertThat(answer).containsExactly(recorded);
        assertThat(answer.getFirst().resolution()).isNotNull();
    }

    /** Only the groups the reply says are still open - a settled group is nobody's question. */
    @Test
    void onlyTheGroupsTheReplyReportsOpenAreReturned() {
        List<GroupRecord> answer = OpenGroupRecords.of(
                List.of(recorded(ZABKA, null), recorded(ORLEN, null)),
                List.of(summary(ZABKA, 0.4)));

        assertThat(answer).extracting(GroupRecord::groupKey).containsExactly(ZABKA.value());
    }

    /**
     * A session with nothing recorded still has to be answerable.
     *
     * <p>The rebuilt record carries no resolution, no suggestion and no decision id, because a reply
     * summary holds none of the three - which is the whole reason the recorded branch comes first.
     */
    @Test
    void anUnrecordedSessionIsAnsweredFromTheReply() {
        List<GroupRecord> answer = OpenGroupRecords.of(List.of(), List.of(summary(ZABKA, 0.4)));

        assertThat(answer).singleElement().satisfies(group -> {
            assertThat(group.groupKey()).isEqualTo(ZABKA.value());
            assertThat(group.valueShare()).isEqualTo(0.4);
            assertThat(group.rowCount()).isEqualTo(3);
            assertThat(group.resolution()).isNull();
            assertThat(group.suggestion()).isNull();
            assertThat(group.decisionId()).isNull();
        });
    }

    /** Same answer for a null list as for an empty one - a recovery may hand over either. */
    @Test
    void aMissingRecordedListFallsBackRatherThanThrowing() {
        assertThat(OpenGroupRecords.of(null, List.of(summary(ZABKA, 0.4))))
                .extracting(GroupRecord::groupKey).containsExactly(ZABKA.value());
    }

    /** Nothing open means nothing to ask, whatever the session holds. */
    @Test
    void nothingOpenIsNoQuestions() {
        assertThat(OpenGroupRecords.of(List.of(recorded(ZABKA, null)), List.of())).isEmpty();
        assertThat(OpenGroupRecords.of(List.of(recorded(ZABKA, null)), null)).isEmpty();
    }

    /** A recorded group whose key is not in the reply leaves the recorded branch empty - so it falls back. */
    @Test
    void recordedGroupsThatMatchNothingFallBackToTheReply() {
        List<GroupRecord> answer =
                OpenGroupRecords.of(List.of(recorded(ORLEN, null)), List.of(summary(ZABKA, 0.4)));

        assertThat(answer).extracting(GroupRecord::groupKey).containsExactly(ZABKA.value());
    }

    private static GroupRecord recorded(GroupKey key, Resolution resolution) {
        return new GroupRecord(key.value(), Type.OUTFLOW, 3,
                Money.of(new BigDecimal("100.00"), "PLN"), List.of("a", "b", "c"), 0.4,
                "ŻABKA", "Zakupy", "MERCHANT", false, resolution, null, null);
    }

    private static GroupSummary summary(GroupKey key, double share) {
        return new GroupSummary(key, Type.OUTFLOW, 3,
                Money.of(new BigDecimal("100.00"), "PLN"), List.of("a", "b", "c"), null, "Zakupy",
                null, false, share);
    }

    private static Resolution resolution() {
        return new Resolution(new CategoryName("Zakupy"), null, Type.OUTFLOW,
                ResolutionSource.PATTERN, 100, false, "learned from a previous statement");
    }
}
