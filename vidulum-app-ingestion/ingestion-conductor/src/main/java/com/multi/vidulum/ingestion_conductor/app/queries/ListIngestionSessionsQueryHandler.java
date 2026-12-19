package com.multi.vidulum.ingestion_conductor.app.queries;

import com.multi.vidulum.ingestion_conductor.domain.DomainIngestionSessionRepository;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@AllArgsConstructor
public class ListIngestionSessionsQueryHandler
        implements com.multi.vidulum.shared.cqrs.queries.QueryHandler<ListIngestionSessionsQuery,
        List<IngestionSessionEntity>> {

    private final DomainIngestionSessionRepository repository;

    /**
     * Another owner's sessions are filtered out rather than refused.
     *
     * <p>A list is not a resource somebody can be denied: asking about a cash flow that is not yours
     * returns nothing, which says the same as 404 without needing a second status code for it.
     */
    @Override
    public List<IngestionSessionEntity> query(ListIngestionSessionsQuery query) {
        return repository.findByCashFlow(query.cashFlowId()).stream()
                .filter(session -> session.getOwnerId().equals(query.askedBy().getId()))
                .toList();
    }
}
