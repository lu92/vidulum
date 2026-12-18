package com.multi.vidulum.ingestion_conductor.saga;

import com.multi.vidulum.ingestion_conductor.api.value.Option;
import com.multi.vidulum.ingestion_conductor.domain.AutoResolveReason;

/**
 * A group settled without asking, and why.
 *
 * <p>Recorded rather than assumed, because "we did not ask about this" and "we asked and nobody
 * answered" are different facts, and so are "too small to matter" and "no option was confident
 * enough". The owner's review list after the import is built from these.
 */
public record AutoResolved(String groupKey, Option applied, AutoResolveReason reason, double valueShare) {
}
