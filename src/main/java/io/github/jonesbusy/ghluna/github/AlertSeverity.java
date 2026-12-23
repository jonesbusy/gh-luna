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

    /**
     * A code scanning alert's severity: its rule's security severity ({@code critical} to {@code low}) when it has
     * one, otherwise the rule's own severity, an {@code error} as high, a {@code warning} as medium and a {@code note}
     * as low.
     */
    public static AlertSeverity ofCodeScanning(String securitySeverity, String ruleSeverity) {
        AlertSeverity security = of(securitySeverity);
        if (security != UNKNOWN) {
            return security;
        }
        return switch (ruleSeverity == null ? "" : ruleSeverity.toLowerCase(Locale.ROOT)) {
            case "error" -> HIGH;
            case "warning" -> MEDIUM;
            case "note" -> LOW;
            default -> UNKNOWN;
        };
    }

    /**
     * A secret scanning alert's severity, which GitHub does not rate: by the secret's validity, an {@code active} one
     * as high, an {@code inactive} one as low, one never checked ({@code unknown}) as medium, and a publicly leaked one a
     * step worse.
     */
    public static AlertSeverity ofSecretScanning(String validity, boolean publiclyLeaked) {
        return switch (validity == null ? "" : validity.toLowerCase(Locale.ROOT)) {
            case "active" -> publiclyLeaked ? CRITICAL : HIGH;
            case "inactive" -> publiclyLeaked ? MEDIUM : LOW;
            default -> publiclyLeaked ? HIGH : MEDIUM;
        };
    }

    /** The word the screens show: critical, high, medium, low, or unknown. */
    public String label() {
        return name().toLowerCase(Locale.ROOT);
    }
}
