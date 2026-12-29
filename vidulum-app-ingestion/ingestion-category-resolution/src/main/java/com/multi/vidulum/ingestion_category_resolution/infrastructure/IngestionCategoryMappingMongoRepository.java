package com.multi.vidulum.ingestion_category_resolution.infrastructure;

import com.multi.vidulum.cashflow.api.Type;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data's half. Nothing outside this package names it.
 *
 * <p><b>Prefixed, because Spring Data derives a bean name from the simple interface name too.</b> v1 owns
 * a {@code CategoryMappingMongoRepository} as well, and sharing the short name did not raise a conflict -
 * it silently left v1's repository uncreated, so the context failed three classes away on
 * {@code FinalizeImportJobCommandHandler} wanting a bean that no longer existed. The cleaner collided more
 * loudly a moment earlier; this one is the same mistake with a quieter symptom.
 */
interface IngestionCategoryMappingMongoRepository extends MongoRepository<CategoryMappingEntity, String> {

    List<CategoryMappingEntity> findByCashFlowId(String cashFlowId);

    Optional<CategoryMappingEntity> findByCashFlowIdAndBankCategoryNameIgnoreCaseAndCategoryType(
            String cashFlowId, String bankCategoryName, Type categoryType);

    long deleteByCashFlowId(String cashFlowId);
}
