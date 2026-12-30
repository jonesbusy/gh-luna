package io.github.jonesbusy.ghluna.git;

import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.Signature;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A page of the commits of a clone, a commit before its parents, with the branches and tags that point to each.
 *
 * @param names what points to a commit, by its hash
 * @param more whether older commits follow
 * @param cut the commits a shallow clone has without their parents: the history goes on, but not here
 * @param refs every branch and tag of the clone: local branches, then remote ones, then tags, the newest first
 */
public record GitLog(
        List<Commit> commits, Map<String, List<Ref>> names, boolean more, Set<String> cut, List<Ref> refs) {

    /** The commits read at once. */
    public static final int PAGE = 200;

    /** Unit separators part the fields, which no hash, date or ref name holds; the message comes last. */
    static final String FORMAT = "%H%x1f%P%x1f%an%x1f%at%x1f%D%x1f%s%x1f%b";

    private static final String SEPARATOR = "\u001f";

    public GitLog {
        commits = List.copyOf(commits);
        names = Map.copyOf(names);
        cut = Set.copyOf(cut);
        refs = List.copyOf(refs);
    }

    public enum Kind {
        /** The checked-out commit, when no branch is. */
        HEAD(""),
        LOCAL("refs/heads/"),
        REMOTE("refs/remotes/"),
        TAG("refs/tags/");

        private final String prefix;

        Kind(String prefix) {
            this.prefix = prefix;
        }
    }

    /**
     * A branch or a tag by its short name.
     *
     * @param head whether it is what the clone has checked out
     */
    public record Ref(Kind kind, String name, boolean head) {

        /** The name git takes for no other ref. */
        public String fullName() {
            return kind == Kind.HEAD ? "HEAD" : kind.prefix + name;
        }

        /** The ref named in full; empty for any other than a branch or a tag, and for a remote's own HEAD. */
        static Optional<Ref> of(String fullName, boolean head) {
            if (fullName.startsWith(Kind.REMOTE.prefix) && fullName.endsWith("/HEAD")) {
                return Optional.empty();
            }
            return Arrays.stream(Kind.values())
                    .filter(kind -> kind != Kind.HEAD && fullName.startsWith(kind.prefix))
                    .findFirst()
                    .map(kind -> new Ref(kind, fullName.substring(kind.prefix.length()), head));
        }
    }

    /** Reads the records of {@code git log -z --format=}{@link #FORMAT}: at most {@code limit}, one more says so. */
    static GitLog parse(
            List<String> records, int limit, Set<String> cut, List<Ref> refs, Map<String, Signature> signatures) {
        List<Commit> commits = new ArrayList<>();
        Map<String, List<Ref>> names = new HashMap<>();
        for (String record : records.subList(0, Math.min(limit, records.size()))) {
            String[] fields = record.split(SEPARATOR, 7);
            if (fields.length < 7) {
                continue;
            }
            List<String> parents = Arrays.stream(fields[1].split(" "))
                    .filter(parent -> !parent.isEmpty())
                    .toList();
            commits.add(new Commit(
                            fields[0],
                            fields[5].strip(),
                            fields[2],
                            instant(fields[3]),
                            Optional.ofNullable(signatures.get(fields[0])))
                    .withParents(parents)
                    .withBody(fields[6].strip()));
            List<Ref> here = names(fields[4]);
            if (!here.isEmpty()) {
                names.put(fields[0], here);
            }
        }
        return new GitLog(commits, names, records.size() > limit, cut, refs);
    }

    /** Reads {@code HEAD -> refs/heads/main, tag: refs/tags/v1, refs/remotes/origin/main}, which git sorts itself. */
    private static List<Ref> names(String decoration) {
        List<Ref> found = new ArrayList<>();
        for (String name : decoration.split(", ")) {
            if (name.equals("HEAD")) {
                found.add(new Ref(Kind.HEAD, "HEAD", true));
            } else if (name.startsWith("HEAD -> ")) {
                Ref.of(name.substring("HEAD -> ".length()), true).ifPresent(found::add);
            } else {
                Ref.of(name.startsWith("tag: ") ? name.substring("tag: ".length()) : name, false)
                        .ifPresent(found::add);
            }
        }
        return List.copyOf(found);
    }

    static Instant instant(String seconds) {
        try {
            return Instant.ofEpochSecond(Long.parseLong(seconds.strip()));
        } catch (NumberFormatException | DateTimeException unreadable) {
            return Instant.EPOCH;
        }
    }
}
