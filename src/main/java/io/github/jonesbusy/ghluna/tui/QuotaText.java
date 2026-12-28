package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.Quota;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The words and the bars of what is left of an agent's plan. Pure. */
final class QuotaText {

    private QuotaText() {}

    /** {@code percent} of {@code columns} filled, whole columns only: an empty bar means nothing is left. */
    static String bar(int percent, int columns) {
        int filled = percent == 0 ? 0 : Math.max(1, percent * columns / 100);
        return "█".repeat(filled) + "░".repeat(columns - filled);
    }

    /** The sign of a window that needs attention, which says so without colour. */
    static String mark(Quota.Window window) {
        return window.exhausted() ? "✗" : window.low() ? "!" : " ";
    }

    static String amount(Quota.Amount amount) {
        return String.format(Locale.ROOT, "%,d of %,d", amount.left(), amount.total());
    }

    /** The time until {@code reset}, in its two largest units: {@code in 42 min}, {@code in 3h 20m}, {@code in 6d 4h}. */
    static String until(Instant reset, Instant now) {
        long minutes = (Duration.between(now, reset).toSeconds() + 59) / 60;
        if (minutes <= 0) {
            return "now";
        }
        if (minutes < 60) {
            return "in " + minutes + " min";
        }
        long hours = minutes / 60;
        return hours < 24 ? "in " + hours + "h " + minutes % 60 + "m" : "in " + hours / 24 + "d " + hours % 24 + "h";
    }

    /** The doctor's rows for the quota of an agent, under the agent's own. */
    static List<DoctorText.Row> rows(Quota quota, Instant now) {
        return switch (quota) {
            case Quota.Left left -> {
                List<DoctorText.Row> rows = new ArrayList<>();
                for (Quota.Window window : left.windows()) {
                    rows.add(DoctorText.Row.of("", status(window), window(window, now)));
                }
                yield rows;
            }
            case Quota.Unlimited _ -> List.of(DoctorText.Row.of("", DoctorText.Status.PASSED, "quota: unlimited"));
            case Quota.Unread unread ->
                List.of(DoctorText.Row.of("", DoctorText.Status.WARNING, "quota not read: " + unread.why()));
            case Quota.ByProvider _ ->
                List.of(DoctorText.Row.of("", DoctorText.Status.MUTED, "quota: depends on the provider"));
        };
    }

    private static DoctorText.Status status(Quota.Window window) {
        return window.exhausted()
                ? DoctorText.Status.FAILED
                : window.low() ? DoctorText.Status.WARNING : DoctorText.Status.PASSED;
    }

    private static String window(Quota.Window window, Instant now) {
        String text = window.label() + ": " + window.percent() + "% left"
                + window.amount().map(amount -> ", " + amount(amount)).orElse("");
        return text
                + window.resets().map(reset -> " · resets " + until(reset, now)).orElse("");
    }
}
