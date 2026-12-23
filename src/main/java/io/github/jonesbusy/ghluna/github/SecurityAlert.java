package io.github.jonesbusy.ghluna.github;

import java.time.Instant;

/**
 * One entry of a repository's security popup, whatever its kind: an alert, or a repository security advisory. A new
 * kind is a record that implements it, with its {@link SecurityKind}.
 */
public sealed interface SecurityAlert permits NumberedAlert, SecurityAdvisory {

    /**
     * What GitHub knows it by in its repository, as its address on GitHub ends: an alert's number, an advisory's GHSA
     * identifier. A read of one alone, and the cursor of the list, go by it.
     */
    String id();

    /** How the screens name it: {@code #12} for an alert, the GHSA identifier for an advisory. */
    String reference();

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
     * One line that says what is wrong: the advisory's summary for Dependabot and for a repository advisory, the rule's
     * description for code scanning, what makes a leaked secret worse for secret scanning (never the secret).
     */
    String summary();

    /**
     * GitHub's {@code state}: open, dismissed, fixed or auto_dismissed; open or resolved for a secret; triage, draft,
     * published, closed or withdrawn for an advisory.
     */
    String state();

    Instant createdAt();

    /** The alert's page on GitHub. */
    String url();
}
