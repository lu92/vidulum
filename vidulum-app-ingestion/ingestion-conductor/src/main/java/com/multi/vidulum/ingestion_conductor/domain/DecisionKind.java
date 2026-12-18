package com.multi.vidulum.ingestion_conductor.domain;

/** What a decision is about. */
public enum DecisionKind {
    /** Which category this group belongs to. */
    CATEGORY,
    /** What the account balance was on the date of the last operation in the file. */
    BALANCE,
    /** Whether to create an adjustment for a difference the owner has seen. */
    ADJUSTMENT
}
