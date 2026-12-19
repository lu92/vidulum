package com.multi.vidulum.ingestion_conductor.app.queries;

import com.multi.vidulum.ingestion_conductor.domain.DomainIngestionSessionRepository;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionNotFoundException;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@AllArgsConstructor
public class GetIngestionSessionQueryHandler
        implements com.multi.vidulum.shared.cqrs.queries.QueryHandler<GetIngestionSessionQuery,
        IngestionSessionEntity> {

    private final DomainIngestionSessionRepository repository;

    /** Absent and not-yours are the same answer - see {@link IngestionSessionNotFoundException}. */
    @Override
    public IngestionSessionEntity query(GetIngestionSessionQuery query) {
        return repository.findById(query.sessionId())
                .filter(session -> session.getOwnerId().equals(query.askedBy().getId()))
                .orElseThrow(() -> new IngestionSessionNotFoundException(query.sessionId()));
    }
}
