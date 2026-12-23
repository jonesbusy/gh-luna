package io.github.jonesbusy.ghluna.github;

import java.util.Locale;

/** How severe GitHub rates an alert, the most severe first, so the natural order sorts a list worst first. */
public enum AlertSeverity {
    CRITICAL,
    HIGH,
    MEDIUM,
    LOW,
    UNKNOWN;

    /** GitHub's word ({@code critical}, {@code high}, {@code medium}, {@code moderate}, {@code low}), any case. */
    public static AlertSeverity of(String word) {
        return switch (word == null ? "" : word.toLowerCase(Locale.ROOT)) {
            case "critical" -> CRITICAL;
            case "high" -> HIGH;
            case "medium", "moderate" -> MEDIUM;
            case "low" -> LOW;
            default -> UNKNOWN;
        };
    }

    /** The word the screens show: critical, high, medium, low, or unknown. */
    public String label() {
        return name().toLowerCase(Locale.ROOT);
    }
}
