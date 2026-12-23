package io.github.jonesbusy.ghluna.github;

import java.time.Instant;

/**
 * One alert of a repository's security popup, whatever its kind. A new kind of alert is a record that implements it,
 * with its {@link SecurityKind}.
 */
public sealed interface SecurityAlert permits DependabotAlert, CodeScanningAlert, SecretScanningAlert {

    /** The alert's number in its repository, as its address on GitHub ends. */
    int number();

    SecurityKind kind();

    AlertSeverity severity();

    /**
     * The severity as the screens name it: {@link AlertSeverity#label()}, or the word GitHub uses when it says more,
     * such as a code scanning rule's {@code warning}.
     */
    default String severityLabel() {
        return severity().label();
    }

    /**
     * One line that says what is wrong: the advisory's summary for Dependabot, the rule's description for code
     * scanning, what makes a leaked secret worse for secret scanning (never the secret).
     */
    String summary();

    /** GitHub's {@code state}: open, dismissed, fixed or auto_dismissed; open or resolved for a secret. */
    String state();

    Instant createdAt();

    /** The alert's page on GitHub. */
    String url();
}
