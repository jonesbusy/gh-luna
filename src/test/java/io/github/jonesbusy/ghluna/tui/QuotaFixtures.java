package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.Quota;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** What is left of the plans of three agents, at the time of the golden frames. */
final class QuotaFixtures {

    static final Quota CLAUDE = new Quota.Left(
            List.of(window("5h", 82, Duration.ofMinutes(200)), window("week", 61, Duration.ofHours(98))));

    /** Its 5 hours exhausted, its week low. */
    static final Quota CODEX =
            new Quota.Left(List.of(window("5h", 0, Duration.ofMinutes(42)), window("week", 9, Duration.ofDays(6))));

    static final Quota COPILOT = new Quota.Left(List.of(new Quota.Window(
            "credits",
            70,
            Optional.of(new Quota.Amount(1050, 1500)),
            Optional.of(TestClock.NOW.plus(Duration.ofDays(12))))));

    private QuotaFixtures() {}

    private static Quota.Window window(String label, int percent, Duration resets) {
        return new Quota.Window(label, percent, Optional.empty(), Optional.of(TestClock.NOW.plus(resets)));
    }
}
