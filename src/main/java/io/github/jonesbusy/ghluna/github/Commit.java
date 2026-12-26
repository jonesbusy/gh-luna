package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * One commit of a pull request or a branch, as GitHub lists it.
 *
 * @param headline the first line of the message
 * @param author the GitHub login of the author, or the name in the commit when the address matches no account
 * @param authoredAt when the commit was written, the epoch when GitHub does not say
 * @param signature whether it is signed and verified, empty where it was not read
 * @param comments how many comments GitHub has on the commit, 0 where it was not read
 * @param parents the full hashes of its parents, the first parent first; empty for a root, or where it was not read
 * @param body the message after its first line, empty when it has none or where it was not read
 */
public record Commit(
        String sha,
        String headline,
        String author,
        Instant authoredAt,
        Optional<Signature> signature,
        int comments,
        List<String> parents,
        String body) {

    public Commit {
        parents = List.copyOf(parents);
    }

    public Commit(
            String sha,
            String headline,
            String author,
            Instant authoredAt,
            Optional<Signature> signature,
            int comments,
            List<String> parents) {
        this(sha, headline, author, authoredAt, signature, comments, parents, "");
    }

    public Commit(String sha, String headline, String author, Instant authoredAt, Optional<Signature> signature) {
        this(sha, headline, author, authoredAt, signature, 0, List.of());
    }

    public Commit(String sha, String headline, String author, Instant authoredAt) {
        this(sha, headline, author, authoredAt, Optional.empty());
    }

    /** The same commit with {@code count} comments, as read again after one was added or deleted. */
    public Commit withComments(int count) {
        return new Commit(sha, headline, author, authoredAt, signature, count, parents, body);
    }

    public Commit withParents(List<String> hashes) {
        return new Commit(sha, headline, author, authoredAt, signature, comments, hashes, body);
    }

    public Commit withBody(String text) {
        return new Commit(sha, headline, author, authoredAt, signature, comments, parents, text);
    }

    /** The first seven characters of the hash, as GitHub shows it. */
    public String shortSha() {
        return shortSha(sha);
    }

    /** {@code sha} as GitHub abbreviates it. */
    public static String shortSha(String sha) {
        return sha.substring(0, Math.min(7, sha.length()));
    }
}
