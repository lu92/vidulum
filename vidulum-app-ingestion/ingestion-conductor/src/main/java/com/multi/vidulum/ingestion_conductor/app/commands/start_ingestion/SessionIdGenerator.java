package com.multi.vidulum.ingestion_conductor.app.commands.start_ingestion;

import com.multi.vidulum.ingestion_conductor.api.SessionId;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Mints session ids: {@code ING-7f3a9c21}.
 *
 * <p><b>Not derived from the file's hash, although that would make the idempotent start structural.</b>
 * It would also be wrong: an owner who compensates an import and uploads the same file again deserves
 * a new session, not a resurrection of the one they just undid. Idempotency is a lookup on the hash
 * (see the start handler), which can take the session's phase into account; a derived id could not.
 *
 * <p>Not {@code BusinessIdGenerator} either: that one keeps Mongo counters so ids are short and
 * human-readable for things an owner quotes - a cash flow, a transaction. A session id travels in a
 * URL and nobody reads it aloud, so a round trip to the database per upload buys nothing.
 *
 * <p>An interface, because a test that asserts on a session id has to know it in advance.
 */
@FunctionalInterface
public interface SessionIdGenerator {

    SessionId next();

    /** What the application wires. */
    @Component
    class RandomSessionIdGenerator implements SessionIdGenerator {

        @Override
        public SessionId next() {
            return SessionId.of("ING-" + UUID.randomUUID().toString().substring(0, 8));
        }
    }
}
