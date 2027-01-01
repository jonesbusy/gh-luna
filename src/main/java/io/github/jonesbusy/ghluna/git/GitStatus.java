package io.github.jonesbusy.ghluna.git;

import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The state of a local clone, read from {@code git status --porcelain=v2 --branch}.
 *
 * @param branch the checked-out branch, or {@link #DETACHED}
 * @param upstream the remote branch this one tracks, when it has one
 * @param ahead commits not yet pushed to the upstream
 * @param behind commits on the upstream not yet pulled
 * @param changed tracked files with changes, staged or not
 * @param untracked new files git does not track yet
 * @param files the change of each file that differs from the last commit, by its path relative to the clone
 * @param origins the path each renamed file had before, by its new path
 * @param pull the pull request the checked-out branch was made for, which has no branch to push to
 * @param remotes the clone's remotes, empty until they are read
 * @param blocked the names of the remotes gh-luna blocked against pushes
 * @param untracking the local branches whose configuration names no remote branch to pull from
 */
public record GitStatus(
        String branch,
        Optional<String> upstream,
        int ahead,
        int behind,
        int changed,
        int untracked,
        Map<String, FileChange> files,
        Map<String, String> origins,
        Optional<Integer> pull,
        List<Remote> remotes,
        Set<String> blocked,
        Set<String> untracking) {

    /** Branch name git prints for a detached HEAD. */
    public static final String DETACHED = "(detached)";

    public GitStatus {
        upstream = upstream == null ? Optional.empty() : upstream;
        files = files == null ? Map.of() : Map.copyOf(files);
        origins = origins == null ? Map.of() : Map.copyOf(origins);
        pull = pull == null ? Optional.empty() : pull;
        remotes = remotes == null ? List.of() : List.copyOf(remotes);
        blocked = blocked == null ? Set.of() : Set.copyOf(blocked);
        untracking = untracking == null ? Set.of() : Set.copyOf(untracking);
    }

    public GitStatus(
            String branch,
            Optional<String> upstream,
            int ahead,
            int behind,
            int changed,
            int untracked,
            Map<String, FileChange> files,
            Map<String, String> origins,
            Optional<Integer> pull,
            List<Remote> remotes) {
        this(branch, upstream, ahead, behind, changed, untracked, files, origins, pull, remotes, Set.of(), Set.of());
    }

    public GitStatus(
            String branch,
            Optional<String> upstream,
            int ahead,
            int behind,
            int changed,
            int untracked,
            Map<String, FileChange> files,
            Map<String, String> origins) {
        this(branch, upstream, ahead, behind, changed, untracked, files, origins, Optional.empty(), List.of());
    }

    public GitStatus(
            String branch,
            Optional<String> upstream,
            int ahead,
            int behind,
            int changed,
            int untracked,
            Map<String, FileChange> files) {
        this(branch, upstream, ahead, behind, changed, untracked, files, Map.of());
    }

    public GitStatus(String branch, Optional<String> upstream, int ahead, int behind, int changed, int untracked) {
        this(branch, upstream, ahead, behind, changed, untracked, Map.of());
    }

    public GitStatus withPull(Optional<Integer> value) {
        return new GitStatus(
                branch,
                upstream,
                ahead,
                behind,
                changed,
                untracked,
                files,
                origins,
                value,
                remotes,
                blocked,
                untracking);
    }

    public GitStatus withRemotes(List<Remote> value) {
        return new GitStatus(
                branch, upstream, ahead, behind, changed, untracked, files, origins, pull, value, blocked, untracking);
    }

    public GitStatus withBlocked(Set<String> value) {
        return new GitStatus(
                branch, upstream, ahead, behind, changed, untracked, files, origins, pull, remotes, value, untracking);
    }

    public GitStatus withUntracking(Set<String> value) {
        return new GitStatus(
                branch, upstream, ahead, behind, changed, untracked, files, origins, pull, remotes, blocked, value);
    }

    /** The remote the checked-out branch tracks, from its upstream's name, when it has one. */
    public Optional<String> upstreamRemote() {
        return upstream.flatMap(name -> remotes.stream()
                .map(Remote::name)
                .filter(remote -> name.startsWith(remote + "/"))
                .max(Comparator.comparingInt(String::length)));
    }

    public Optional<FileChange> change(String path) {
        return Optional.ofNullable(files.get(path));
    }

    /** Whether a file under {@code folder}, at any depth, has a change. */
    public boolean changedUnder(String folder) {
        String prefix = folder + "/";
        return files.keySet().stream().anyMatch(path -> path.startsWith(prefix));
    }

    /** The files deleted from the working tree or the index: git no longer lists them, but the tree shows them. */
    public List<String> deleted() {
        return files.entrySet().stream()
                .filter(entry -> entry.getValue() == FileChange.DELETED)
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
    }

    /** Whether a reset would drop the same work as in {@code other}: the same branch, upstream, commits and changes. */
    boolean sameWork(GitStatus other) {
        return branch.equals(other.branch)
                && upstream.equals(other.upstream)
                && ahead == other.ahead
                && files.equals(other.files);
    }

    public boolean detached() {
        return DETACHED.equals(branch);
    }

    public boolean clean() {
        return changed == 0 && untracked == 0;
    }

    /** Unknown lines are ignored. */
    public static GitStatus parse(List<String> lines) {
        return parse(lines, false);
    }

    /**
     * Reads the records of {@code git status --porcelain=v2 -z}: paths come as they are, not quoted, and a rename's
     * former path is the record after it.
     */
    public static GitStatus parseRecords(List<String> records) {
        return parse(records, true);
    }

    private static GitStatus parse(List<String> lines, boolean records) {
        String branch = "(unknown)";
        Optional<String> upstream = Optional.empty();
        // Git still names an upstream deleted on the remote, but then counts nothing against it
        boolean counted = false;
        int ahead = 0;
        int behind = 0;
        int changed = 0;
        int untracked = 0;
        Map<String, FileChange> files = new LinkedHashMap<>();
        Map<String, String> origins = new LinkedHashMap<>();
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (line.startsWith("# branch.head ")) {
                branch = line.substring("# branch.head ".length()).trim();
            } else if (line.startsWith("# branch.upstream ")) {
                upstream = Optional.of(
                        line.substring("# branch.upstream ".length()).trim());
            } else if (line.startsWith("# branch.ab ")) {
                // Format: "# branch.ab +AHEAD -BEHIND"
                String[] counts = line.substring("# branch.ab ".length()).trim().split(" ");
                if (counts.length == 2) {
                    ahead = Math.abs(Integer.parseInt(counts[0]));
                    behind = Math.abs(Integer.parseInt(counts[1]));
                    counted = true;
                }
            } else if (line.startsWith("? ")) {
                untracked++;
                files.put(line.substring(2), FileChange.UNTRACKED);
            } else if (line.startsWith("1 ")) {
                changed++;
                pathAfter(line, 8).ifPresent(path -> files.put(path, FileChange.ofOrdinary(line.substring(2, 4))));
            } else if (line.startsWith("2 ") && records) {
                changed++;
                // Format: "2 XY sub mH mI mW hH hI Xscore path", then "origPath" as its own record
                Optional<String> path = pathAfter(line, 9);
                Optional<String> origin = index + 1 < lines.size() ? Optional.of(lines.get(++index)) : Optional.empty();
                path.ifPresent(renamed -> {
                    files.put(renamed, FileChange.RENAMED);
                    origin.ifPresent(before -> origins.put(renamed, before));
                });
            } else if (line.startsWith("2 ")) {
                changed++;
                // Format: "2 XY sub mH mI mW hH hI Xscore path<TAB>origPath"
                pathAfter(line, 9).ifPresent(paths -> {
                    int tab = paths.indexOf('\t');
                    String path = tab < 0 ? paths : paths.substring(0, tab);
                    files.put(path, FileChange.RENAMED);
                    if (tab >= 0) {
                        origins.put(path, paths.substring(tab + 1));
                    }
                });
            } else if (line.startsWith("u ")) {
                changed++;
                pathAfter(line, 10).ifPresent(path -> files.put(path, FileChange.CONFLICTED));
            }
        }
        return new GitStatus(
                branch, counted ? upstream : Optional.empty(), ahead, behind, changed, untracked, files, origins);
    }

    /** The rest of {@code line} after {@code fields} fields separated by one space: the path, which may hold spaces. */
    private static Optional<String> pathAfter(String line, int fields) {
        String[] parts = line.split(" ", fields + 1);
        return parts.length > fields && !parts[fields].isEmpty() ? Optional.of(parts[fields]) : Optional.empty();
    }
}
