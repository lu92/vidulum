package com.multi.vidulum.ingestion_staging.api;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_canonical.PaymentMethod;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import com.multi.vidulum.shared.module.ModuleApi;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("The row store contract reads and cannot write")
class StagingApiContractTest {

    /**
     * The point of the whole artifact, asserted rather than promised: there is no saving method, so
     * the edge cannot grow into writing another module's collection.
     */
    @Test
    void theContractExposesNoWritingMethod() {
        assertThat(IngestionRowsApi.class).isInterface();
        assertThat(ModuleApi.class.isAssignableFrom(IngestionRowsApi.class)).isTrue();

        for (Method method : IngestionRowsApi.class.getDeclaredMethods()) {
            assertThat(method.getName())
                    .withFailMessage("%s looks like a write - this contract only reads", method.getName())
                    .doesNotStartWith("save").doesNotStartWith("store").doesNotStartWith("write")
                    .doesNotStartWith("delete").doesNotStartWith("remove").doesNotStartWith("update")
                    .doesNotStartWith("mark").doesNotStartWith("apply").doesNotStartWith("discard");
            assertThat(method.getReturnType())
                    .withFailMessage("%s returns void, which only a command does", method.getName())
                    .isNotEqualTo(void.class);
        }
    }

    /** No storage type may reach this surface, or the storage shape stops being replaceable. */
    @Test
    void noMongoTypeReachesTheContractSurface() {
        for (Method method : IngestionRowsApi.class.getDeclaredMethods()) {
            assertThat(method.getReturnType().getName()).doesNotContain("mongodb").doesNotContain("bson");
            for (Class<?> parameter : method.getParameterTypes()) {
                assertThat(parameter.getName()).doesNotContain("mongodb").doesNotContain("bson");
                assertThat(parameter.getName()).doesNotContain("org.springframework.data");
            }
        }
    }

    /**
     * {@code PENDING_MAPPING} is gone, and a loop is how it stays gone.
     *
     * <p>Not being settled yet is a property of the group in the session, not a fault of the row -
     * which is exactly what stops one unsettled group from blocking a whole statement.
     */
    @Test
    void validationHasThreeStatesAndNoneOfThemIsPendingMapping() {
        assertThat(ValidationStatus.values()).hasSize(3);
        assertThat(EnumSet.allOf(ValidationStatus.class))
                .containsExactlyInAnyOrder(ValidationStatus.VALID, ValidationStatus.REJECTED,
                        ValidationStatus.DUPLICATE);
        assertThat(EnumSet.allOf(ValidationStatus.class))
                .extracting(Enum::name)
                .allSatisfy(name -> assertThat(name).doesNotContain("PENDING"));
    }

    @ParameterizedTest
    @EnumSource(ValidationStatus.class)
    void everyStatusIsAcceptedByTheAllFilter(ValidationStatus status) {
        assertThat(RowFilter.all().statuses()).contains(status);
    }

    @Test
    void anEmptyFilterMeansEveryStatusRatherThanNone() {
        assertThat(new RowFilter(null, null, null).statuses())
                .containsExactlyInAnyOrderElementsOf(EnumSet.allOf(ValidationStatus.class));
        assertThat(new RowFilter(Set.of(), null, null).statuses()).hasSize(3);
    }

    /** Three answers, not two: "every row" and "every unresolved row" are different questions. */
    @Test
    void aNullFlagMeansEitherRatherThanFalse() {
        StagedRowView resolved = row(ValidationStatus.VALID, resolution(), "CC1000000001");
        StagedRowView untouched = row(ValidationStatus.VALID, null, null);

        assertThat(RowFilter.all().accepts(resolved)).isTrue();
        assertThat(RowFilter.all().accepts(untouched)).isTrue();

        RowFilter onlyUnresolved = new RowFilter(EnumSet.of(ValidationStatus.VALID), false, null);
        assertThat(onlyUnresolved.accepts(untouched)).isTrue();
        assertThat(onlyUnresolved.accepts(resolved)).isFalse();
    }

    @Test
    void theValidFilterKeepsDuplicatesAndRejectsOut() {
        assertThat(RowFilter.valid().accepts(row(ValidationStatus.VALID, null, null))).isTrue();
        assertThat(RowFilter.valid().accepts(row(ValidationStatus.DUPLICATE, null, null))).isFalse();
        assertThat(RowFilter.valid().accepts(row(ValidationStatus.REJECTED, null, null))).isFalse();
        assertThat(RowFilter.importedOnly().accepts(row(ValidationStatus.VALID, resolution(), "CC1000000001")))
                .isTrue();
        assertThat(RowFilter.importedOnly().accepts(row(ValidationStatus.VALID, resolution(), null)))
                .isFalse();
    }

    /** The invariant to assert instead of absolute counts, which are only facts after a run. */
    @Test
    void countsAgreeOrTheyAreWrong() {
        assertThat(new RowCounts(402, 381, 15, 6, 381, 381, 0).countersAgree()).isTrue();
        assertThat(new RowCounts(402, 381, 15, 7, 0, 0, 0).countersAgree()).isFalse();
        assertThat(RowCounts.none().countersAgree()).isTrue();
        assertThat(new RowCounts(402, 381, 15, 6, 300, 0, 0).unresolved()).isEqualTo(81);
    }

    @Test
    void aPageKnowsWhetherThereIsMore() {
        assertThat(new RowPage(List.of(), 0, 100, 402L).hasMore()).isTrue();
        assertThat(new RowPage(List.of(), 4, 100, 402L).hasMore()).isFalse();
        assertThat(RowPage.empty(0, 100).hasMore()).isFalse();
    }

    /**
     * The id of the <b>existing</b> cash change, not the incoming row's - the documented mistake this
     * field's name is meant to prevent repeating.
     */
    @Test
    void aDuplicateNamesTheCashChangeItCollidesWith() {
        StagedRowView duplicate = new StagedRowView("r1", 7, canonicalRow(),
                ValidationStatus.DUPLICATE, List.of("already imported"), "CC1000000001", false,
                GroupKey.selfTransfer(), null, null, null);

        assertThat(duplicate.duplicateOfCashChangeId()).isEqualTo("CC1000000001");
        assertThat(duplicate.isImported()).isFalse();
        assertThat(duplicate.isResolved()).isFalse();
    }

    @Test
    void aFallbackResolutionIsProvisional() {
        Resolution fallback = new Resolution(new CategoryName("Uncategorized"), null, Type.OUTFLOW,
                ResolutionSource.FALLBACK, 0, true, "nothing settled it");

        assertThat(row(ValidationStatus.VALID, fallback, "CC1000000001").isProvisional()).isTrue();
        assertThat(row(ValidationStatus.VALID, resolution(), "CC1000000001").isProvisional()).isFalse();
    }

    @Test
    void errorsAreNeverNull() {
        assertThat(new StagedRowView("r1", 2, canonicalRow(), ValidationStatus.VALID, null, null,
                false, GroupKey.selfTransfer(), null, null, null).errors()).isEmpty();
    }

    private static Resolution resolution() {
        return new Resolution(new CategoryName("Subskrypcje"), new CategoryName("Rozrywka"),
                Type.OUTFLOW, ResolutionSource.USER, 100, false, "owner said so");
    }

    private static StagedRowView row(ValidationStatus status, Resolution resolution, String cashChangeId) {
        return new StagedRowView("r1", 2, canonicalRow(), status, List.of(), null, false,
                GroupKey.ofMerchant("ŻABKA", "Zakupy kartą", Type.OUTFLOW), resolution,
                cashChangeId, null);
    }

    private static CanonicalRow canonicalRow() {
        return new CanonicalRow(BankTransactionId.of("FBC075"), "ŻABKA POLSKA 4521", null, "Zakupy kartą",
                new BigDecimal("21.99"), "PLN", Type.OUTFLOW, LocalDate.parse("2025-12-31"), null,
                null, null, "ŻABKA", 0.92, PaymentMethod.CARD, TransactionClassification.MERCHANT,
                null, null);
    }
}
