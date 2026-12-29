package com.multi.vidulum.ingestion_category_resolution.infrastructure;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.ingestion_category_resolution.domain.CategoryMapping;
import com.multi.vidulum.ingestion_category_resolution.domain.DomainCategoryMappingRepository;
import com.multi.vidulum.ingestion_conductor.api.value.MappingId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * The adapter, and the only class that knows a mapping is a Mongo document.
 *
 * <p>Package-private, like every implementation of a contract in this family - a consumer injects
 * {@link DomainCategoryMappingRepository} and never names this. {@code ModuleBoundariesArchTest} checks
 * that, which is how nine public listeners were found the day the family entered the bootstrap.
 */
@Component
@RequiredArgsConstructor
class MongoCategoryMappingRepository implements DomainCategoryMappingRepository {

    private final IngestionCategoryMappingMongoRepository mappings;

    @Override
    public CategoryMapping save(CategoryMapping mapping) {
        return mappings.save(CategoryMappingEntity.from(mapping)).toDomain();
    }

    @Override
    public Optional<CategoryMapping> findById(MappingId mappingId) {
        return mappings.findById(mappingId.value()).map(CategoryMappingEntity::toDomain);
    }

    @Override
    public List<CategoryMapping> findAllFor(CashFlowId cashFlowId) {
        return mappings.findByCashFlowId(cashFlowId.id()).stream()
                .map(CategoryMappingEntity::toDomain)
                .toList();
    }

    @Override
    public Optional<CategoryMapping> findFor(CashFlowId cashFlowId, String bankCategoryName,
                                             Type categoryType) {
        if (bankCategoryName == null || bankCategoryName.isBlank()) {
            // A blank bank category is not a lookup, it is every row the bank left uncategorised - 265
            // of 791 on the Pekao fixture. Answering it from one mapping would decide all of them.
            return Optional.empty();
        }
        return mappings
                .findByCashFlowIdAndBankCategoryNameIgnoreCaseAndCategoryType(
                        cashFlowId.id(), bankCategoryName.trim(), categoryType)
                .map(CategoryMappingEntity::toDomain);
    }

    @Override
    public long deleteAllFor(CashFlowId cashFlowId) {
        return mappings.deleteByCashFlowId(cashFlowId.id());
    }
}
