package com.multi.vidulum.ingestion_conductor.api.value;

/**
 * Who decided a group's category.
 *
 * <p>Recorded on every resolved row because it answers two questions later: whether the owner may be
 * asked to review it, and whether a synchronisation is allowed to overwrite it. The first five are
 * free - no model is consulted.
 */
public enum ResolutionSource {
    /** The counterparty is one of the owner's own accounts. */
    SELF_TRANSFER,
    /** The bank's category name already exists in the cash flow. */
    DIRECT,
    /** A pattern learned from an earlier decision of this owner. */
    PATTERN,
    /** A stored mapping for this bank category. */
    MAPPING,
    /** The classification word settles it on its own. */
    CLASSIFICATION,
    /** The model suggested it and the confidence was high enough to take without asking. */
    AI,
    /** A person said so. */
    USER,
    /** Nothing settled it, so the policy's fallback applied - always provisional. */
    FALLBACK
}
