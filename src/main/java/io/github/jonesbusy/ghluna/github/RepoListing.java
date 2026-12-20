package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Outcome of listing the repositories the token can reach. */
public sealed interface RepoListing {

    /** A listing that has an owner and a list of repositories: the partial one and the final one. */
    interface Found {
        String login();

        String tokenSource();

        List<RepoRef> repos();

        /** Fork and archived flags by repository; a repository missing from the map has neither. */
        Map<RepoRef, RepoFlags> flags();

        /** When each repository was last pushed to; a repository missing from the map was never pushed. */
        Map<RepoRef, Instant> pushed();
    }

    /**
     * The token's owner and every repository they can reach: their own, collaborator repositories and organisation
     * repositories where the token has access. {@code notice} is set when GitHub could not answer and the list is the
     * one saved before, or stops partway.
     */
    record Listed(
            String login,
            String tokenSource,
            List<RepoRef> repos,
            Map<RepoRef, RepoFlags> flags,
            Map<RepoRef, Instant> pushed,
            Optional<String> notice)
            implements RepoListing, Found {

        public Listed {
            repos = List.copyOf(repos);
            flags = Map.copyOf(flags);
            pushed = Map.copyOf(pushed);
        }

        public Listed(
                String login,
                String tokenSource,
                List<RepoRef> repos,
                Map<RepoRef, RepoFlags> flags,
                Map<RepoRef, Instant> pushed) {
            this(login, tokenSource, repos, flags, pushed, Optional.empty());
        }

        public Listed(String login, String tokenSource, List<RepoRef> repos, Map<RepoRef, RepoFlags> flags) {
            this(login, tokenSource, repos, flags, Map.of());
        }

        public Listed(String login, String tokenSource, List<RepoRef> repos) {
            this(login, tokenSource, repos, Map.of());
        }
    }

    /** Some pages are in, more are still coming. {@code repos} holds what has arrived so far. */
    record Partial(
            String login,
            String tokenSource,
            List<RepoRef> repos,
            Map<RepoRef, RepoFlags> flags,
            Map<RepoRef, Instant> pushed)
            implements RepoListing, Found {

        public Partial {
            repos = List.copyOf(repos);
            flags = Map.copyOf(flags);
            pushed = Map.copyOf(pushed);
        }

        public Partial(String login, String tokenSource, List<RepoRef> repos, Map<RepoRef, RepoFlags> flags) {
            this(login, tokenSource, repos, flags, Map.of());
        }

        public Partial(String login, String tokenSource, List<RepoRef> repos) {
            this(login, tokenSource, repos, Map.of());
        }
    }

    /** The signed-in user and the organisations they belong to, for choosing a scope. */
    record Owners(String login, String tokenSource, List<String> organisations) implements RepoListing {}

    /** The scope is local only: GitHub was not asked, so there is no list and nothing is loading. */
    record Skipped() implements RepoListing {}

    /** No token was found, so nothing was asked. */
    record NoToken() implements RepoListing {}

    /** GitHub rejected the token. {@code tokenSource} says where it came from. */
    record Rejected(String tokenSource) implements RepoListing {}

    /** The call failed for another reason (network, rate limit, server error). */
    record Failed(String message) implements RepoListing {}
}
