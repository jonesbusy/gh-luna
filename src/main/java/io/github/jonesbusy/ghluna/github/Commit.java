package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.Optional;

/**
 * One commit of a pull request or a branch, as GitHub lists it.
 *
 * @param headline the first line of the message
 * @param author the GitHub login of the author, or the name in the commit when the address matches no account
 * @param authoredAt when the commit was written, the epoch when GitHub does not say
 * @param signature whether it is signed and verified, empty where it was not read
 */
public record Commit(String sha, String headline, String author, Instant authoredAt, Optional<Signature> signature) {

    public Commit(String sha, String headline, String author, Instant authoredAt) {
        this(sha, headline, author, authoredAt, Optional.empty());
    }

    /** The first seven characters of the hash, as GitHub shows it. */
    public String shortSha() {
        return sha.length() > 7 ? sha.substring(0, 7) : sha;
    }
}
