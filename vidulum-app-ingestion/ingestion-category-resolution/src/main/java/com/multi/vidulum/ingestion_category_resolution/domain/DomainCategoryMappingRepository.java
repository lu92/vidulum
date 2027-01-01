package com.multi.vidulum.ingestion_category_resolution.domain;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.ingestion_conductor.api.value.MappingId;

import java.util.List;
import java.util.Optional;

/**
 * Where this module keeps what it has been taught, stated as a question rather than as a database.
 *
 * <p>Narrow on purpose: the ladder reads <b>all</b> of a cash flow's mappings once per pass, because
 * asking per group would be the same answer fetched thirty-eight times - the measurement the whole design
 * of this family rests on. There is deliberately no "find by bank category": that lookup happens in
 * memory, against the list already fetched.
 */
public interface DomainCategoryMappingRepository {

    CategoryMapping save(CategoryMapping mapping);

    Optional<CategoryMapping> findById(MappingId mappingId);

    /** Everything this cash flow has been taught, in one read. */
    List<CategoryMapping> findAllFor(CashFlowId cashFlowId);

    /** What answers for one bank word in one direction, which is at most one mapping. */
    Optional<CategoryMapping> findFor(CashFlowId cashFlowId, String bankCategoryName, Type categoryType);

    /** Used by {@code forget} (R7); answers how many were dropped. */
    long deleteAllFor(CashFlowId cashFlowId);
}
