package com.multi.vidulum.ingestion_conductor.domain;

/** Why a decision was settled without the owner answering it. */
public enum AutoResolveReason {
    /** Nobody answered within the policy's window, so the recommendation applied. */
    TTL,
    /** The group was too small in value to be worth a question. */
    IMMATERIAL,
    /** The best option was not confident enough to be worth asking about. */
    LOW_CONFIDENCE
}
