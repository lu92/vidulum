package com.multi.vidulum.ingestion_staging.infrastructure;

import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;
import com.multi.vidulum.ingestion_staging.domain.DomainIngestionRowRepository;
import com.multi.vidulum.ingestion_staging.domain.IngestionRowEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;

/** The domain interface, answered by Mongo. */
@Component
@RequiredArgsConstructor
public class MongoIngestionRowRepository implements DomainIngestionRowRepository {

    /** By line, because a person reading rejected rows is comparing them against a file. */
    private static final Sort BY_LINE = Sort.by(Sort.Direction.ASC, "lineNo");

    private final IngestionRowMongoRepository repository;

    @Override
    public List<IngestionRowEntity> saveAll(Collection<IngestionRowEntity> rows) {
        return repository.saveAll(rows);
    }

    @Override
    public IngestionRowEntity save(IngestionRowEntity row) {
        return repository.save(row);
    }

    @Override
    public List<IngestionRowEntity> findBySession(SessionId sessionId,
                                                  Collection<ValidationStatus> statuses,
                                                  int page, int size) {
        return repository.findBySessionIdAndStatusIn(sessionId.value(), statuses,
                PageRequest.of(page, size, BY_LINE));
    }

    @Override
    public long countBySession(SessionId sessionId, Collection<ValidationStatus> statuses) {
        return repository.countBySessionIdAndStatusIn(sessionId.value(), statuses);
    }

    @Override
    public List<IngestionRowEntity> findByGroup(SessionId sessionId, String groupKey, int page, int size) {
        return repository.findBySessionIdAndGroupKey(sessionId.value(), groupKey,
                PageRequest.of(page, size, BY_LINE));
    }

    @Override
    public long countByGroup(SessionId sessionId, String groupKey) {
        return repository.countBySessionIdAndGroupKey(sessionId.value(), groupKey);
    }

    @Override
    public List<IngestionRowEntity> findAllBySession(SessionId sessionId) {
        return repository.findBySessionId(sessionId.value());
    }

    @Override
    public long deleteBySession(SessionId sessionId) {
        return repository.deleteBySessionId(sessionId.value());
    }
}
