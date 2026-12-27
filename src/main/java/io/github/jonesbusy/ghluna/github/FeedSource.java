package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Objects;

/** Whose activity the feed lists. Every source holds 300 events at most, from the last 30 days. */
public sealed interface FeedSource {

    /** What the people and repositories the signed-in user follows did: the dashboard's feed. */
    record Received() implements FeedSource {}

    /** What the signed-in user did, private events included. */
    record Mine() implements FeedSource {}

    record PublicProfile(String login, boolean organisation) implements FeedSource {}

    /** What happened in one repository. */
    record Repository(RepoRef repo) implements FeedSource {

        public Repository {
            Objects.requireNonNull(repo, "repo");
        }
    }

    /** What happened in an organisation, as a member sees it: private events included. */
    record Organisation(String login) implements FeedSource {

        public Organisation {
            Objects.requireNonNull(login, "login");
        }
    }

    FeedSource RECEIVED = new Received();

    FeedSource MINE = new Mine();

    /** The source in a few words, as the feed's title says it. */
    default String label() {
        return switch (this) {
            case Received _ -> "Feed";
            case Mine _ -> "Your activity";
            case PublicProfile profile -> "Activity of @" + profile.login();
            case Repository repository -> repository.repo().fullName();
            case Organisation organisation -> organisation.login();
        };
    }
}
