package io.github.jonesbusy.ghluna.repo;

import java.util.Locale;
import java.util.Optional;

/**
 * Whose repositories the picker shows. The list is loaded for one scope at a time, so a long account does not have
 * to load in full.
 */
public sealed interface RepoScope {

    /** Only the clones found on disk. GitHub is not asked, so it is quick and works without a token. */
    record Local() implements RepoScope {}

    /** The signed-in user's own repositories. The default. */
    record Personal() implements RepoScope {}

    /** The repositories the signed-in user starred, of any owner. */
    record Starred() implements RepoScope {}

    /** One organisation or user, by login. */
    record Owner(String login) implements RepoScope {

        public Owner {
            if (RepoRef.parse(login + "/x").isEmpty()) {
                throw new IllegalArgumentException("Not a GitHub login: " + login);
            }
        }
    }

    /** Every repository the token can reach. Slow for large accounts, so it is only loaded after a warning. */
    record Everything() implements RepoScope {}

    /** Short label for the header and the context dialog. */
    static String label(RepoScope scope, Optional<String> login) {
        return switch (scope) {
            case Personal ignored ->
                login.map(name -> "personal (" + name + ")").orElse("personal");
            case Owner owner -> owner.login();
            case Everything ignored -> "everything";
            case Local ignored -> "local";
            case Starred ignored -> "starred";
        };
    }

    /**
     * Whether a repository belongs in this scope. A personal scope with no login yet accepts everything. A starred scope
     * cannot tell from the name: only GitHub's list says, so it accepts nothing here.
     */
    static boolean includes(RepoScope scope, RepoRef repo, Optional<String> login) {
        return switch (scope) {
            case Personal ignored ->
                login.map(name -> repo.owner().equalsIgnoreCase(name)).orElse(true);
            case Owner owner ->
                repo.owner().toLowerCase(Locale.ROOT).equals(owner.login().toLowerCase(Locale.ROOT));
            case Everything ignored -> true;
            case Local ignored -> true;
            case Starred ignored -> false;
        };
    }
}
