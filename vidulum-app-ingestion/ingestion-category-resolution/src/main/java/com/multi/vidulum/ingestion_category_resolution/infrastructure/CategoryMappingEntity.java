package com.multi.vidulum.ingestion_category_resolution.infrastructure;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.ingestion_category_resolution.domain.CategoryMapping;
import com.multi.vidulum.ingestion_conductor.api.value.MappingAction;
import com.multi.vidulum.ingestion_conductor.api.value.MappingId;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.ZonedDateTime;

/**
 * One mapping as one document.
 *
 * <p><b>The collection is {@code ingestion_category_mappings}, not {@code category_mappings}</b>, and the
 * difference is not cosmetic: {@code bank_data_ingestion} - the v1 module this family replaces - owns a
 * class of the same simple name on {@code category_mappings}, with a different shape. Sharing the name
 * would have the two generations reading each other's documents and failing to deserialise them, which is
 * the sort of defect that appears only once there is data. They run side by side until X4.
 *
 * <p><b>Storage holds text; the domain holds types.</b> The same rule {@code CashChangeEntity} follows,
 * and for the reason this repository has already paid for: a document that re-validates what it stored
 * turns one bad row into an unreadable collection. Conversion happens at both edges here.
 *
 * <p><b>{@code @Version} is a real conditional write here</b>, unlike the one that would sit on an
 * embedded array: a mapping is its own document, so the second of two concurrent saves gets a conflict
 * rather than overwriting the first in silence.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document("ingestion_category_mappings")
@CompoundIndex(name = "cf_bank_category_idx",
        def = "{'cashFlowId': 1, 'bankCategoryName': 1, 'categoryType': 1}", unique = true)
public class CategoryMappingEntity {

    @Id
    private String mappingId;
    private String cashFlowId;
    private String bankCategoryName;
    private String targetCategoryName;
    private String parentCategoryName;
    private Type categoryType;
    private MappingAction action;
    private Integer confidence;
    private ResolutionSource learnedFrom;
    private ZonedDateTime createdAt;
    private ZonedDateTime updatedAt;

    /**
     * Spring Data writes this; nothing else may.
     *
     * <p>The annotation alone does nothing unless index and auditing support are on - the lesson F1 paid
     * for with 28 decorative {@code @Indexed} annotations - but {@code @Version} is honoured by the
     * repository itself, which is why {@code CategoryMappingStorageTest} asserts a conflict rather than
     * asserting the annotation exists.
     */
    @Version
    private Long version;

    public static CategoryMappingEntity from(CategoryMapping mapping) {
        return CategoryMappingEntity.builder()
                .mappingId(mapping.mappingId().value())
                .cashFlowId(mapping.cashFlowId().id())
                .bankCategoryName(mapping.bankCategoryName())
                .targetCategoryName(mapping.targetCategoryName().name())
                .parentCategoryName(mapping.parentCategoryName() == null
                        ? null : mapping.parentCategoryName().name())
                .categoryType(mapping.categoryType())
                .action(mapping.action())
                .confidence(mapping.confidence())
                .learnedFrom(mapping.learnedFrom())
                .createdAt(mapping.createdAt())
                .updatedAt(mapping.updatedAt())
                .version(mapping.version())
                .build();
    }

    public CategoryMapping toDomain() {
        return new CategoryMapping(
                MappingId.of(mappingId),
                CashFlowId.of(cashFlowId),
                bankCategoryName,
                new CategoryName(targetCategoryName),
                parentCategoryName == null ? null : new CategoryName(parentCategoryName),
                categoryType,
                action,
                confidence,
                learnedFrom,
                createdAt,
                updatedAt,
                version);
    }
}
