package io.github.jonesbusy.ghluna.github;

import java.time.Instant;

/**
 * One alert of a repository's security popup, whatever its kind. A new kind of alert is a record that implements it,
 * with its {@link SecurityKind}.
 */
public sealed interface SecurityAlert permits DependabotAlert {

    /** The alert's number in its repository, as its address on GitHub ends. */
    int number();

    SecurityKind kind();

    AlertSeverity severity();

    /** One line that says what is wrong: the advisory's summary for Dependabot. */
    String summary();

    /** GitHub's {@code state}: open, dismissed, fixed or auto_dismissed. */
    String state();

    Instant createdAt();

    /** The alert's page on GitHub. */
    String url();
}
