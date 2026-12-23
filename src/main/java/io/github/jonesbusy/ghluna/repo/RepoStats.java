package io.github.jonesbusy.ghluna.repo;

import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;

/**
 * The figures of a repository on one branch, from its clone or from GitHub. They come in steps, the slow ones last: a
 * figure not read yet, or that its source does not give, is empty.
 *
 * @param fromClone whether git counted them in the clone, otherwise GitHub did
 * @param branch the branch they are of; empty on a detached commit
 * @param latest when the newest commit was authored
 * @param branches the local branches of a clone, or the branches on GitHub
 * @param remoteBranches the branches a clone knows on its remotes
 * @param size the bytes git's objects take in a clone
 * @param empty whether there is no commit yet
 * @param shallow whether the clone has the end of the history only: it cannot count it
 * @param historyFrom the branch on GitHub a shallow clone's history was counted on
 * @param hash how the repository names its commits, empty when its source does not say
 * @param refStorage how a clone stores its branches and tags: {@code files} or {@code reftable}
 */
public record RepoStats(
        boolean fromClone,
        Optional<String> branch,
        Optional<Instant> latest,
        History history,
        Optional<Integer> branches,
        Optional<Integer> remoteBranches,
        Optional<Integer> tags,
        Optional<Long> size,
        boolean empty,
        boolean shallow,
        Optional<String> historyFrom,
        Optional<HashAlgorithm> hash,
        Optional<String> refStorage) {

    /** The algorithm of the object names: 40 hexadecimal digits with SHA-1, 64 with SHA-256. */
    public enum HashAlgorithm {
        SHA1("SHA-1"),
        SHA256("SHA-256");

        private final String label;

        HashAlgorithm(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        /** The algorithm git and GitHub write as {@code sha1} or {@code sha256}; empty for any other text. */
        public static Optional<HashAlgorithm> of(String name) {
            return Arrays.stream(values())
                    .filter(algorithm -> algorithm.name().equalsIgnoreCase(name.strip()))
                    .findFirst();
        }
    }

    /**
     * What takes a walk of the whole history, and changes only with the head commit.
     *
     * @param first when the oldest commit without a parent was authored
     */
    public record History(Optional<Long> commits, Optional<Instant> first, Optional<Integer> contributors) {

        public static final History UNREAD = new History(Optional.empty(), Optional.empty(), Optional.empty());

        public History withFirst(Optional<Instant> value) {
            return new History(commits, value, contributors);
        }

        public History withContributors(Optional<Integer> value) {
            return new History(commits, first, value);
        }

        public boolean complete() {
            return commits.isPresent() && first.isPresent() && contributors.isPresent();
        }
    }

    public RepoStats withHistory(History value) {
        return new RepoStats(
                fromClone,
                branch,
                latest,
                value,
                branches,
                remoteBranches,
                tags,
                size,
                empty,
                shallow,
                historyFrom,
                hash,
                refStorage);
    }

    public RepoStats withHash(Optional<HashAlgorithm> value) {
        return new RepoStats(
                fromClone,
                branch,
                latest,
                history,
                branches,
                remoteBranches,
                tags,
                size,
                empty,
                shallow,
                historyFrom,
                value,
                refStorage);
    }

    /** The figures of a shallow clone with the history GitHub counted. */
    public RepoStats withHistoryOf(RepoStats github) {
        return new RepoStats(
                fromClone,
                branch,
                latest,
                github.history(),
                branches,
                remoteBranches,
                tags,
                size,
                empty,
                shallow,
                github.branch(),
                hash,
                refStorage);
    }
}
