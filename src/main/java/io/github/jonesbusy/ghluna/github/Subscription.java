package io.github.jonesbusy.ghluna.github;

import java.util.Optional;

/**
 * Whether the user receives notifications from a repository, an issue or a pull request: GraphQL's {@code
 * SubscriptionState}, the only states its API can set. GitHub's custom watch (releases only, say) is not among them, and
 * only its own page changes it. GitHub's schema allows a null state in place of one of these, which may be a custom
 * watch (not confirmed): that state is unknown, and gh-luna never reads it as one of these.
 */
public enum Subscription {
    /** Notified of every conversation: "All Activity" on a repository, "Subscribed" on a thread. */
    SUBSCRIBED,
    /** Notified only when participating or mentioned: GitHub's default, "Not watching" on a repository. */
    UNSUBSCRIBED,
    /** Never notified. */
    IGNORED;

    /** GraphQL's value, which {@code updateSubscription} takes. */
    public String apiValue() {
        return name();
    }

    /** The state GitHub reports, empty for a value this version does not know. */
    public static Optional<Subscription> of(String value) {
        for (Subscription state : values()) {
            if (state.name().equals(value)) {
                return Optional.of(state);
            }
        }
        return Optional.empty();
    }

    /** How GitHub's watch menu names the state on a repository. */
    public String watchLabel() {
        return switch (this) {
            case UNSUBSCRIBED -> "Participating and @mentions";
            case SUBSCRIBED -> "All Activity";
            case IGNORED -> "Ignore";
        };
    }

    /** What GitHub's watch menu says the state does on a repository. */
    public String watchHelp() {
        return switch (this) {
            case UNSUBSCRIBED -> "Only when participating or @mentioned";
            case SUBSCRIBED -> "Every conversation in the repository";
            case IGNORED -> "Never, not even when @mentioned";
        };
    }
}
