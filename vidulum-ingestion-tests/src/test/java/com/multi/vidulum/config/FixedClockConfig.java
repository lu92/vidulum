package com.multi.vidulum.config;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * The family's test clock, and the one number in it that is a decision rather than a convention.
 *
 * <h2>Why 2026-01-15 and not 2022-01-01</h2>
 *
 * <p>{@code FixedClockConfig} in {@code vidulum-cashflow-tests} freezes time at 2022-01-01, and
 * copying that here would make every test pass while testing nothing. The canonical fixtures hold
 * real statements: Nest runs to 2025-12-31 and <b>Pekao to 2026-01-09</b>. {@code ImportWindow}
 * rejects a transaction dated in the future, so a clock in 2022 makes <i>every</i> row "in the
 * future" - the flow would answer with nothing but rejections, the assertions about rejection
 * handling would pass, and the import they exist to cover would never run.
 *
 * <p>It is Pekao that sets the lower bound, not Nest. A clock anywhere between 2026-01-09 and today
 * would do; 2026-01-15 leaves a few days of margin without drifting so far that a test about "this
 * month" becomes meaningless.
 *
 * <h2>What this does not do</h2>
 *
 * <p>Fixed only. Tests of decision TTL, session retention and step deadlines need a clock that can be
 * pushed forward, and that is <b>task T12</b> - two beans chosen by a test profile, plus the proof
 * that a clock placed before the data rejects every row. Deliberately not done here, so the task
 * boundary stays where the board says it is.
 */
@TestConfiguration
public class FixedClockConfig {

    /** The instant every test in this module sees, unless T12 has given it a movable one. */
    public static final ZonedDateTime FIXED_NOW = ZonedDateTime.parse("2026-01-15T10:00:00Z[UTC]");

    @Bean
    @Primary
    public Clock clock() {
        return Clock.fixed(FIXED_NOW.toInstant(), ZoneId.of("UTC"));
    }
}
