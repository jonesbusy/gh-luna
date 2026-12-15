package io.github.jonesbusy.ghluna.repo;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** The URL a new clone is made from, in the protocol the user already works with, and hints when git cannot log in. */
public final class CloneUrls {

    private CloneUrls() {}

    /**
     * The URL to clone {@code repo} from: SSH or HTTPS as most of the clones already on disk use, since that is the
     * login git already has; with no clone to go by, as {@code gh config get git_protocol} says, otherwise HTTPS. gh
     * writes {@code https} into its config on first run, so its setting alone does not show what works.
     *
     * @param ghProtocol gh's {@code git_protocol} setting, when gh has one
     * @param knownUrls the GitHub remote URLs of the clones found on disk
     */
    public static String forRepo(RepoRef repo, Optional<String> ghProtocol, List<String> knownUrls) {
        return ssh(ghProtocol, knownUrls)
                ? "git@github.com:" + repo.fullName() + ".git"
                : "https://github.com/" + repo.fullName() + ".git";
    }

    static boolean ssh(Optional<String> ghProtocol, List<String> knownUrls) {
        long ssh = knownUrls.stream().filter(CloneUrls::isSsh).count();
        long https =
                knownUrls.stream().filter(url -> url.startsWith("https://")).count();
        if (ssh != https) {
            return ssh > https;
        }
        return ghProtocol
                .map(value -> value.strip().toLowerCase(Locale.ROOT))
                .filter("ssh"::equals)
                .isPresent();
    }

    private static boolean isSsh(String url) {
        return url.startsWith("ssh://") || url.matches("^[^/:@\\s]+@[^/:\\s]+:.*");
    }

    /** What to do when git cannot log in, after git's own message; the message alone otherwise. */
    public static String withHint(String gitMessage) {
        String lower = gitMessage.toLowerCase(Locale.ROOT);
        if (lower.contains("could not read username") || lower.contains("authentication failed")) {
            return gitMessage + ". git has no GitHub login for HTTPS: run gh auth setup-git, or gh config set"
                    + " git_protocol ssh to clone over SSH";
        }
        if (lower.contains("permission denied (publickey)") || lower.contains("host key verification failed")) {
            return gitMessage + ". git cannot log in over SSH: check your SSH key, or gh config set git_protocol https";
        }
        return gitMessage;
    }
}
