package com.multi.vidulum.ingestion_staging.app.commands;

import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;
import com.multi.vidulum.ingestion_staging.domain.DomainIngestionRowRepository;
import com.multi.vidulum.ingestion_staging.domain.IngestionRowEntity;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The row store, in a map, for the tests in this package.
 *
 * <p>Keyed by {@code rowId} like the real one, which is what makes re-validating the same instruction
 * overwrite 402 documents instead of adding 402 more - the property the production repository relies on
 * for VALIDATE to be idempotent. A double keyed by anything else would hide that.
 *
 * <p>One double for one contract. The eight methods are implemented rather than stubbed, because the
 * alternative - a second copy per test file, each filling in only what it happens to call - is how a
 * ninth method gets added and three doubles answer differently.
 *
 * <p>It sits in {@code app.commands} rather than under one step's package because three steps use it:
 * validating writes the rows, applying a resolution changes them, marking and discarding finish with
 * them. It started under {@code validate_rows} and moved up the moment the second caller appeared.
 */
public class InMemoryIngestionRows implements DomainIngestionRowRepository {

    private final Map<String, IngestionRowEntity> rows = new LinkedHashMap<>();

    public Map<String, IngestionRowEntity> stored() {
        return rows;
    }

    @Override
    public List<IngestionRowEntity> saveAll(Collection<IngestionRowEntity> saved) {
        saved.forEach(row -> rows.put(row.getRowId(), row));
        return List.copyOf(saved);
    }

    @Override
    public IngestionRowEntity save(IngestionRowEntity row) {
        rows.put(row.getRowId(), row);
        return row;
    }

    @Override
    public List<IngestionRowEntity> findBySession(SessionId sessionId,
                                                 Collection<ValidationStatus> statuses,
                                                 int page, int size) {
        List<IngestionRowEntity> matching = ofSession(sessionId).stream()
                .filter(row -> statuses == null || statuses.isEmpty()
                        || statuses.contains(row.getStatus()))
                .toList();
        int from = Math.min(page * size, matching.size());
        return matching.subList(from, Math.min(from + size, matching.size()));
    }

    @Override
    public long countBySession(SessionId sessionId, Collection<ValidationStatus> statuses) {
        return ofSession(sessionId).stream()
                .filter(row -> statuses == null || statuses.isEmpty()
                        || statuses.contains(row.getStatus()))
                .count();
    }

    @Override
    public List<IngestionRowEntity> findByGroup(SessionId sessionId, String groupKey, int page,
                                                int size) {
        List<IngestionRowEntity> matching = ofSession(sessionId).stream()
                .filter(row -> groupKey.equals(row.getGroupKey()))
                .toList();
        int from = Math.min(page * size, matching.size());
        return matching.subList(from, Math.min(from + size, matching.size()));
    }

    @Override
    public long countByGroup(SessionId sessionId, String groupKey) {
        return ofSession(sessionId).stream()
                .filter(row -> groupKey.equals(row.getGroupKey()))
                .count();
    }

    @Override
    public List<IngestionRowEntity> findAllBySession(SessionId sessionId) {
        return ofSession(sessionId);
    }

    @Override
    public long deleteBySession(SessionId sessionId) {
        List<IngestionRowEntity> toRemove = ofSession(sessionId);
        toRemove.forEach(row -> rows.remove(row.getRowId()));
        return toRemove.size();
    }

    private List<IngestionRowEntity> ofSession(SessionId sessionId) {
        return rows.values().stream()
                .filter(row -> row.getSessionId().equals(sessionId.value()))
                .toList();
    }
}
