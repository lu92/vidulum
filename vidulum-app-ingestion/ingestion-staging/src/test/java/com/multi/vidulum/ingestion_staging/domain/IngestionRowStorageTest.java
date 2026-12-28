package com.multi.vidulum.ingestion_staging.domain;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.PaymentMethod;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import com.multi.vidulum.ingestion_staging.api.StagedRowView;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;
import com.multi.vidulum.ingestion_staging.infrastructure.IngestionRowDataCleaner;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.Query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * The storage shape, checked where it can be checked without a database.
 *
 * <p>Whether these indexes actually exist in Mongo is task T8, on a running container - an annotation
 * proves nothing, as this codebase learned when 28 of them created no index at all. What belongs here
 * is that the annotations are present, that the row is a document of its own, and that the cleaner
 * empties rather than drops.
 */
@DisplayName("A row is its own document, indexed and expiring, and the cleaner does not drop it")
class IngestionRowStorageTest {

    /**
     * One document per row - the property the whole uniqueness argument rests on.
     *
     * <p>MongoDB permits repeats inside one document's array, so 402 rows embedded in a session could
     * never be made unique by an index. This is the arrangement that makes
     * {@code (cashFlowId, original.bankTransactionId)} real.
     */
    @Test
    void shouldBeADocumentOfItsOwn() {
        assertThat(IngestionRowEntity.class.isAnnotationPresent(Document.class)).isTrue();
        assertThat(IngestionRowEntity.class.getAnnotation(Document.class).value())
                .isEqualTo("ingestion_rows");
        assertThat(fieldNamed("rowId").isAnnotationPresent(Id.class)).isTrue();
    }

    @Test
    void shouldDeclareBothCompoundIndexes() {
        List<CompoundIndex> indexes = Arrays.asList(
                IngestionRowEntity.class.getAnnotation(CompoundIndexes.class) == null
                        ? new CompoundIndex[]{IngestionRowEntity.class.getAnnotation(CompoundIndex.class)}
                        : IngestionRowEntity.class.getAnnotation(CompoundIndexes.class).value());

        assertThat(indexes).extracting(CompoundIndex::name)
                .containsExactlyInAnyOrder("session_status_idx", "cf_bank_txn_idx");
        assertThat(indexes).filteredOn(index -> index.name().equals("cf_bank_txn_idx"))
                .singleElement()
                .satisfies(index -> assertThat(index.def())
                        .withFailMessage("the duplicate check reads the bank's own id inside the "
                                + "canonical row, so the index has to reach into it")
                        .contains("original.bankTransactionId"));
    }

    /** Rows expire; the session's record of what was done with them does not. */
    @Test
    void shouldExpireRowsRatherThanTheProcessRecord() {
        Field expiresAt = fieldNamed("expiresAt");

        assertThat(expiresAt.isAnnotationPresent(Indexed.class)).isTrue();
        assertThat(expiresAt.getAnnotation(Indexed.class).expireAfter())
                .withFailMessage("'0s' means Mongo removes the document when expiresAt passes, rather "
                        + "than that many seconds later")
                .isEqualTo("0s");
    }

    @Test
    void shouldIndexEveryFieldSomethingLooksUpBy() {
        assertThat(List.of("sessionId", "cashFlowId", "groupKey"))
                .allSatisfy(name -> assertThat(fieldNamed(name).isAnnotationPresent(Indexed.class))
                        .withFailMessage("%s is queried but not indexed", name)
                        .isTrue());
    }

    @Test
    void shouldEmptyTheCollectionWithoutDroppingIt() {
        MongoTemplate mongoTemplate = mock(MongoTemplate.class);

        new IngestionRowDataCleaner().clean(mongoTemplate);

        verify(mongoTemplate).remove(any(Query.class), eq(IngestionRowEntity.class));
        verify(mongoTemplate, never()).dropCollection(any(Class.class));
        verify(mongoTemplate, never()).dropCollection(any(String.class));
    }

    /**
     * The canonical row is stored as itself, with one mapping path out.
     *
     * <p>A second, hand-written copy of this mapping is how {@code bankTransactionId} once came back
     * null from storage while the other path was complete.
     */
    @Test
    void shouldMapToTheViewWithoutLosingAField() {
        CanonicalRow original = canonicalRow();
        IngestionRowEntity row = IngestionRowEntity.builder()
                .rowId("r1").sessionId("ING-1").cashFlowId("CF10000001").lineNo(7)
                .original(original).status(ValidationStatus.DUPLICATE)
                .errors(List.of("already imported"))
                .duplicateOfCashChangeId("CC1000000001")
                .selfTransfer(true).groupKey("CLASS|BANK_FEE")
                .createdAt(Instant.parse("2026-01-15T10:00:00Z"))
                .expiresAt(Instant.parse("2026-01-16T10:00:00Z"))
                .build();

        StagedRowView view = row.toView();

        assertThat(view)
                .usingRecursiveComparison()
                .isEqualTo(new StagedRowView("r1", 7, original, ValidationStatus.DUPLICATE,
                        List.of("already imported"), "CC1000000001", true,
                        new com.multi.vidulum.ingestion_canonical.GroupKey("CLASS|BANK_FEE"),
                        null, null, null));
        assertThat(view.original().bankTransactionId())
                .withFailMessage("the field that was once lost to a second mapping path")
                .isEqualTo(BankTransactionId.of("FBC0750C18A28987"));
    }

    @Test
    void shouldSurviveARowThatHasNotBeenGroupedYet() {
        IngestionRowEntity row = IngestionRowEntity.builder()
                .rowId("r1").original(canonicalRow()).status(ValidationStatus.VALID).build();

        assertThat(row.toView().groupKey()).isNull();
        assertThat(row.isResolved()).isFalse();
        assertThat(row.isImported()).isFalse();
    }

    private static CanonicalRow canonicalRow() {
        return new CanonicalRow(BankTransactionId.of("FBC0750C18A28987"), "Prowizja za przelew", "Prowizja", "Opłaty",
                new BigDecimal("10.00"), "PLN", Type.OUTFLOW, LocalDate.parse("2025-12-31"),
                LocalDate.parse("2025-12-31"), "PL93187010452083105656550001", null, null, null,
                PaymentMethod.OTHER, TransactionClassification.BANK_FEE, "bank fee", null);
    }

    private static Field fieldNamed(String name) {
        return Arrays.stream(IngestionRowEntity.class.getDeclaredFields())
                .filter(field -> field.getName().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no field named " + name));
    }
}
