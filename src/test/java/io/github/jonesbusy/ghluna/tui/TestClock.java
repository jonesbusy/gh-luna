package io.github.jonesbusy.ghluna.tui;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

/** The time the tests run at: the fixtures were updated shortly before it, so none of them is stale. */
final class TestClock {

    static final Instant NOW = Instant.parse("2026-12-12T13:00:00Z");

    static final Clock FIXED = Clock.fixed(NOW, ZoneOffset.UTC);

    private TestClock() {}
}
