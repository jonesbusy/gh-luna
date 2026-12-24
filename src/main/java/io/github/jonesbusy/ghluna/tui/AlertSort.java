package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.CodeScanningAlert;
import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.SecretScanningAlert;
import io.github.jonesbusy.ghluna.github.SecurityAdvisory;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * The orders {@code S} offers in the security popup, each kind its own, the default first: {@link #SEVERITY}, worst then
 * newest, as GitHub's security tab sorts them. Ties fall back to that default, then to the alert's id, so the list never
 * jumps between reads. The alerts GitHub lists later take their place in the order.
 */
public enum AlertSort {
    SEVERITY("severity"),
    NEWEST("newest"),
    OLDEST("oldest"),
    PACKAGE("package"),
    MANIFEST("manifest"),
    EPSS("EPSS"),
    RULE("rule"),
    FILE("file"),
    TOOL("tool"),
    SECRET_TYPE("kind of secret"),
    PROVIDER("provider"),
    UPDATED("recently updated"),
    PUBLISHED("newest published"),
    STATE("state"),
    GHSA("GHSA"),
    REPORTER("reporter");

    private static final Map<SecurityKind, List<AlertSort>> CHOICES = Map.of(
            SecurityKind.DEPENDABOT, List.of(SEVERITY, NEWEST, OLDEST, PACKAGE, MANIFEST, EPSS),
            SecurityKind.CODE_SCANNING, List.of(SEVERITY, NEWEST, OLDEST, RULE, FILE, TOOL),
            SecurityKind.SECRET_SCANNING, List.of(SEVERITY, NEWEST, OLDEST, SECRET_TYPE, PROVIDER),
            SecurityKind.ADVISORIES, List.of(SEVERITY, UPDATED, PUBLISHED, STATE, GHSA, REPORTER));

    /** An advisory's states in the order they come: the work in progress first. */
    private static final List<String> STATES = List.of("triage", "draft", "published", "closed", "withdrawn");

    private final String label;

    AlertSort(String label) {
        this.label = label;
    }

    /** The orders {@code S} offers for {@code kind}, the default first. */
    public static List<AlertSort> choices(SecurityKind kind) {
        return CHOICES.get(kind);
    }

    /** How the popup lists the order and the count names it: a secret's severity is its validity. */
    public String label(SecurityKind kind) {
        return this == SEVERITY && kind == SecurityKind.SECRET_SCANNING ? "validity" : label;
    }

    /** {@code alerts}, already in the default order, in this one: the sort is stable, so ties keep the default. */
    List<SecurityAlert> sorted(List<SecurityAlert> alerts) {
        return this == SEVERITY ? alerts : alerts.stream().sorted(comparator()).toList();
    }

    private Comparator<SecurityAlert> comparator() {
        return switch (this) {
            case SEVERITY -> RepoPopup.Security.ORDER;
            case NEWEST -> Comparator.comparing(SecurityAlert::createdAt).reversed();
            case OLDEST -> Comparator.comparing(SecurityAlert::createdAt);
            case PACKAGE -> text(alert -> alert instanceof DependabotAlert dependabot ? dependabot.packageName() : "");
            case MANIFEST -> text(alert -> alert instanceof DependabotAlert dependabot ? dependabot.manifest() : "");
            // Highest first, one GitHub does not rate last
            case EPSS ->
                Comparator.comparingDouble((SecurityAlert alert) -> alert instanceof DependabotAlert dependabot
                        ? -dependabot
                                .epss()
                                .map(DependabotAlert.Epss::probability)
                                .orElse(-1.0)
                        : 1.0);
            case RULE -> text(alert -> alert instanceof CodeScanningAlert scanning ? scanning.ruleId() : "");
            case FILE ->
                text(alert -> alert instanceof CodeScanningAlert scanning
                                ? scanning.instance().path()
                                : "")
                        .thenComparingInt(alert -> alert instanceof CodeScanningAlert scanning
                                ? scanning.instance().startLine()
                                : 0);
            case TOOL -> text(alert -> alert instanceof CodeScanningAlert scanning ? scanning.toolName() : "");
            case SECRET_TYPE -> text(alert -> alert instanceof SecretScanningAlert secret ? secret.typeName() : "");
            case PROVIDER -> text(alert -> alert instanceof SecretScanningAlert secret ? secret.provider() : "");
            case UPDATED ->
                Comparator.comparing((SecurityAlert alert) ->
                                alert instanceof SecurityAdvisory advisory ? advisory.updatedAt() : Instant.EPOCH)
                        .reversed();
            // One never published goes last
            case PUBLISHED ->
                Comparator.comparing((SecurityAlert alert) -> alert instanceof SecurityAdvisory advisory
                                ? advisory.published().orElse(Instant.EPOCH)
                                : Instant.EPOCH)
                        .reversed();
            case STATE ->
                Comparator.comparingInt(alert -> {
                    int index = STATES.indexOf(alert.state());
                    return index < 0 ? STATES.size() : index;
                });
            case GHSA -> text(alert -> alert instanceof SecurityAdvisory advisory ? advisory.ghsaId() : "");
            // Nobody known goes last
            case REPORTER ->
                text(alert -> alert instanceof SecurityAdvisory advisory
                        ? advisory.reporters().stream().findFirst().orElse("")
                        : "");
        };
    }

    /** By a text, ignoring case, an empty one last. */
    private static Comparator<SecurityAlert> text(Function<SecurityAlert, String> field) {
        return Comparator.comparing((SecurityAlert alert) -> field.apply(alert).isBlank())
                .thenComparing(alert -> field.apply(alert).toLowerCase(Locale.ROOT));
    }
}
