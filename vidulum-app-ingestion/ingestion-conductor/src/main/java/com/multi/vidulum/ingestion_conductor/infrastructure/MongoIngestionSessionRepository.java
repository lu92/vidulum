package com.multi.vidulum.ingestion_conductor.infrastructure;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.domain.Fingerprint;
import com.multi.vidulum.ingestion_conductor.domain.DomainIngestionSessionRepository;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** The domain interface, answered by Mongo. */
@Component
@RequiredArgsConstructor
public class MongoIngestionSessionRepository implements DomainIngestionSessionRepository {

    /** Everything that is not an ending - derived from the enum, so a new phase cannot be forgotten. */
    private static final List<IngestionPhase> RUNNING = Arrays.stream(IngestionPhase.values())
            .filter(phase -> !phase.isTerminal())
            .toList();

    private final IngestionSessionMongoRepository repository;

    @Override
    public IngestionSessionEntity save(IngestionSessionEntity session) {
        return repository.save(session);
    }

    @Override
    public Optional<IngestionSessionEntity> findById(SessionId sessionId) {
        return repository.findById(sessionId.value());
    }

    @Override
    public List<IngestionSessionEntity> findByCashFlow(CashFlowId cashFlowId) {
        return repository.findByCashFlowIdOrderByCreatedAtDesc(cashFlowId.id());
    }

    @Override
    public Optional<SessionId> activeSessionIdFor(CashFlowId cashFlowId) {
        return repository.findIdByCashFlowIdAndPhaseIn(cashFlowId.id(), RUNNING).stream()
                .findFirst()
                .map(IngestionSessionMongoRepository.SessionIdOnly::getSessionId)
                .map(SessionId::of);
    }

    @Override
    public Optional<IngestionSessionEntity> findBySha256(CashFlowId cashFlowId,
                                                        Fingerprint canonicalCsvFingerprint) {
        // Unwrapped here and nowhere else: the index and the derived query are on a plain string field.
        return repository.findByCashFlowIdAndCanonicalCsvSha256(cashFlowId.id(),
                canonicalCsvFingerprint.value());
    }

    @Override
    public List<IngestionSessionEntity> findStalled(Instant deadlineBefore) {
        return repository.findStalled(RUNNING, deadlineBefore);
    }
}
