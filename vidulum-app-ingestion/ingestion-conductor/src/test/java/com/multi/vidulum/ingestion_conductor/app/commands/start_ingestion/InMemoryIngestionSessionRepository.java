package com.multi.vidulum.ingestion_conductor.app.commands.start_ingestion;

import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.domain.Fingerprint;
import com.multi.vidulum.ingestion_conductor.domain.DomainIngestionSessionRepository;
import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The repository, in a map.
 *
 * <p>So the use case can be exercised with the real handler, the real saga and the real parser - the
 * component level from CLAUDE.md: no Spring, real collaborators, one in-memory store. What it cannot
 * answer is whether the indexes and the optimistic lock exist, which is task T8 on a running Mongo.
 */
class InMemoryIngestionSessionRepository implements DomainIngestionSessionRepository {

    private final Map<String, IngestionSessionEntity> sessions = new LinkedHashMap<>();
    private int saves;

    @Override
    public IngestionSessionEntity save(IngestionSessionEntity session) {
        saves++;
        sessions.put(session.getSessionId(), session);
        return session;
    }

    @Override
    public Optional<IngestionSessionEntity> findById(SessionId sessionId) {
        return Optional.ofNullable(sessions.get(sessionId.value()));
    }

    @Override
    public List<IngestionSessionEntity> findByCashFlow(CashFlowId cashFlowId) {
        return sessions.values().stream()
                .filter(session -> session.getCashFlowId().equals(cashFlowId.id()))
                .sorted(Comparator.comparing(IngestionSessionEntity::getCreatedAt).reversed())
                .toList();
    }

    @Override
    public Optional<SessionId> activeSessionIdFor(CashFlowId cashFlowId) {
        return sessions.values().stream()
                .filter(session -> session.getCashFlowId().equals(cashFlowId.id()))
                .filter(session -> !session.isTerminal())
                .findFirst()
                .map(IngestionSessionEntity::id);
    }

    @Override
    public Optional<IngestionSessionEntity> findBySha256(CashFlowId cashFlowId,
                                                            Fingerprint canonicalCsvFingerprint) {
        return sessions.values().stream()
                .filter(session -> session.getCashFlowId().equals(cashFlowId.id()))
                .filter(session -> canonicalCsvFingerprint.value().equals(session.getCanonicalCsvSha256()))
                .findFirst();
    }

    @Override
    public List<IngestionSessionEntity> findStalled(Instant deadlineBefore) {
        return new ArrayList<>(sessions.values()).stream()
                .filter(session -> !session.isTerminal())
                .filter(session -> session.currentStep()
                        .map(step -> step.isOverdue(deadlineBefore)).orElse(false))
                .toList();
    }

    int size() {
        return sessions.size();
    }

    int saveCount() {
        return saves;
    }
}
