package com.multi.vidulum.ingestion_category_resolution.infrastructure;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.ingestion_category_resolution.domain.CategoryMapping;
import com.multi.vidulum.ingestion_conductor.api.value.MappingAction;
import com.multi.vidulum.ingestion_conductor.api.value.MappingId;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.Query;

import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Task R1: a mapping is its own document, keyed so it cannot be stored twice, and the cleaner leaves the
 * indexes alone.
 *
 * <p>No Mongo here on purpose. What this test can answer - which collection, which index, whether the
 * cleaner drops - it answers from the annotations and a mock in milliseconds. What it cannot answer, that
 * the index is actually <i>in the database</i>, is the thing F1 proved a test over annotations cannot: 28
 * of them were decoration until index creation was switched on. That assertion belongs to an integration
 * test with a running Mongo, and {@code TradeUniquenessIndexTest} is the pattern for it.
 */
@DisplayName("R1: a mapping is one document, unique per bank word, and survives the cleaner's indexes")
class CategoryMappingStorageTest {

    private static final ZonedDateTime NOW = ZonedDateTime.parse("2026-01-15T10:00:00Z");

    /**
     * The collection name, and the one assertion that would have cost real data.
     *
     * <p>{@code bank_data_ingestion} owns a {@code CategoryMappingEntity} of the same simple name on
     * {@code category_mappings}, with a different shape. The two generations run side by side until X4,
     * so a shared collection would have each reading documents the other wrote and failing to
     * deserialise them.
     */
    @Test
    @DisplayName("It lives in its own collection, not in v1's")
    void shouldNotShareACollectionWithTheModuleItReplaces() {
        assertThat(CategoryMappingEntity.class.isAnnotationPresent(Document.class)).isTrue();
        assertThat(CategoryMappingEntity.class.getAnnotation(Document.class).value())
                .withFailMessage("sharing category_mappings with v1 would have both generations reading "
                        + "documents of the other's shape")
                .isEqualTo("ingestion_category_mappings");
    }

    /**
     * One mapping per bank word per direction, enforced by the database rather than by a check.
     *
     * <p>Unlike the cash flow's imported transactions - an embedded array, where a unique index cannot
     * help and the guard had to live in the aggregate - a mapping is one document per row, so this is the
     * storage shape where a unique constraint does what it says.
     */
    @Test
    @DisplayName("The same bank word cannot be mapped twice in one direction")
    void shouldBeUniquePerCashFlowBankWordAndDirection() {
        CompoundIndex index = CategoryMappingEntity.class.getAnnotation(CompoundIndex.class);

        assertThat(index).isNotNull();
        assertThat(index.unique())
                .withFailMessage("without unique, two answers to one question both persist and the "
                        + "ladder picks whichever Mongo returns first")
                .isTrue();
        assertThat(index.def())
                .contains("cashFlowId")
                .contains("bankCategoryName")
                .as("direction is part of the key: Transfer as income is not Transfer as spending")
                .contains("categoryType");
    }

    @Test
    @DisplayName("It carries a version, because two tabs can answer one question at once")
    void shouldCarryAVersionForConditionalWrites() throws NoSuchFieldException {
        assertThat(CategoryMappingEntity.class.getDeclaredField("version")
                .isAnnotationPresent(Version.class))
                .withFailMessage("a mapping is one document, so @Version here is a real conditional "
                        + "write rather than the decoration it would be on an embedded array")
                .isTrue();
        assertThat(CategoryMappingEntity.class.getDeclaredField("mappingId")
                .isAnnotationPresent(Id.class)).isTrue();
    }

    @Test
    @DisplayName("The cleaner empties the collection and never drops it")
    void shouldEmptyTheCollectionWithoutDroppingIt() {
        MongoTemplate mongoTemplate = mock(MongoTemplate.class);

        new IngestionCategoryMappingDataCleaner().clean(mongoTemplate);

        verify(mongoTemplate).remove(any(Query.class), eq(CategoryMappingEntity.class));
        verify(mongoTemplate, never()).dropCollection(any(Class.class));
        verify(mongoTemplate, never()).dropCollection(any(String.class));
    }

    /**
     * One mapping path out and back, asserted whole.
     *
     * <p>A second hand-written copy of this mapping is how {@code bankTransactionId} once came back null
     * from storage while the other path was complete - the test caught it, review would not have.
     */
    @Test
    @DisplayName("A mapping survives the round trip with every field intact")
    void shouldMapBothWaysWithoutLosingAField() {
        CategoryMapping original = new CategoryMapping(MappingId.of("MAP-1"),
                CashFlowId.of("CF10000001"), "Zakupy kartą", new CategoryName("Groceries"),
                new CategoryName("Living"), Type.OUTFLOW, MappingAction.CREATE_SUBCATEGORY,
                85, ResolutionSource.AI, NOW, NOW, 3L);

        assertThat(CategoryMappingEntity.from(original).toDomain())
                .usingRecursiveComparison()
                .isEqualTo(original);
    }

    /** A top-level target stores and reads back as absent, not as the string "null". */
    @Test
    @DisplayName("A null parent survives the round trip as a null parent")
    void shouldKeepATopLevelTargetTopLevel() {
        CategoryMapping topLevel = new CategoryMapping(MappingId.of("MAP-2"),
                CashFlowId.of("CF10000001"), "Opłaty i prowizje", new CategoryName("Bank fees"),
                null, Type.OUTFLOW, MappingAction.CREATE_NEW, null, ResolutionSource.USER, NOW, NOW,
                null);

        assertThat(CategoryMappingEntity.from(topLevel).toDomain().parentCategoryName()).isNull();
    }
}
