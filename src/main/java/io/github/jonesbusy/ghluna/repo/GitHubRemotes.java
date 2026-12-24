package io.github.jonesbusy.ghluna.repo;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads GitHub repositories out of git remote URLs, and orders the remotes of a clone: the first names the repository
 * a clone opens on, and every one names a repository the clone belongs to.
 *
 * <p>Accepted: {@code git@github.com:owner/repo.git}, {@code ssh://git@github.com/owner/repo}, {@code
 * https://github.com/owner/repo} and {@code git://github.com/owner/repo}. Any other host is not a GitHub repository
 * for now (GitHub Enterprise and SSH host aliases come later).
 */
public final class GitHubRemotes {

    /** A named git remote and its URL, as {@code git remote -v} reports it. */
    public record Remote(String name, String url) {}

    /** The remote that was picked, and the repository it points to. */
    public record Match(Remote remote, RepoRef repo) {}

    /**
     * Preferred remote names, in order. {@code origin} is what was cloned: a fork's clone opens on the fork, and most
     * have no {@code upstream}, since the fork is synced on GitHub.
     */
    static final List<String> PREFERRED = List.of("origin", "upstream", "github");

    private static final Pattern SCP_LIKE =
            Pattern.compile("^(?:[^@/\\s]+@)?github\\.com:(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern URL_LIKE = Pattern.compile(
            "^(?:ssh|https?|git)://(?:[^@/\\s]+@)?github\\.com(?::\\d+)?/(.+)$", Pattern.CASE_INSENSITIVE);

    private GitHubRemotes() {}

    /** The GitHub repository a remote URL points to, or empty when the URL is not a GitHub repository. */
    public static Optional<RepoRef> fromUrl(String url) {
        if (url == null) {
            return Optional.empty();
        }
        String value = url.strip();
        Matcher matcher = SCP_LIKE.matcher(value);
        if (!matcher.matches()) {
            matcher = URL_LIKE.matcher(value);
            if (!matcher.matches()) {
                return Optional.empty();
            }
        }
        String path = matcher.group(1).replaceAll("/+$", "");
        if (path.endsWith(".git")) {
            path = path.substring(0, path.length() - ".git".length());
        }
        return RepoRef.parse(path);
    }

    /**
     * Picks the remote to use: {@code origin}, then {@code upstream}, then {@code github}, then the first other remote
     * that points to GitHub. Remotes that are not GitHub repositories are skipped.
     */
    public static Optional<Match> choose(List<Remote> remotes) {
        return all(remotes).stream().findFirst();
    }

    /**
     * Every remote that points to GitHub, in the order {@link #choose} picks from: a repository two remotes name comes
     * twice, once for each.
     */
    public static List<Match> all(List<Remote> remotes) {
        List<Remote> ordered = new ArrayList<>();
        for (String preferred : PREFERRED) {
            remotes.stream()
                    .filter(remote -> remote.name().equals(preferred))
                    .findFirst()
                    .ifPresent(ordered::add);
        }
        remotes.stream().filter(remote -> !PREFERRED.contains(remote.name())).forEach(ordered::add);
        List<Match> matches = new ArrayList<>();
        for (Remote remote : ordered) {
            fromUrl(remote.url()).ifPresent(repo -> matches.add(new Match(remote, repo)));
        }
        return List.copyOf(matches);
    }

    /** The GitHub repositories the remotes name, each once, in the order {@link #choose} picks from. */
    public static List<RepoRef> repos(List<Remote> remotes) {
        return all(remotes).stream().map(Match::repo).distinct().toList();
    }

    /** The name of the remote that names {@code repo}, {@code origin} first when two do. */
    public static Optional<String> remoteFor(List<Remote> remotes, RepoRef repo) {
        return all(remotes).stream()
                .filter(match -> match.repo().equals(repo))
                .map(match -> match.remote().name())
                .findFirst();
    }
}
