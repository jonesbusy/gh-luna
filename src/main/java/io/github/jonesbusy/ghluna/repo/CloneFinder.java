package io.github.jonesbusy.ghluna.repo;

import io.github.jonesbusy.ghluna.process.Processes;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Finds the git clones under a folder, and the clone that a folder is inside. A clone is a directory with a
 * {@code .git} entry: a directory for a normal clone, a file for a linked worktree.
 */
@Singleton
public final class CloneFinder {

    /** Scan depth below the root: the root itself is depth 0. Covers flat and one-level-nested layouts. */
    public static final int DEFAULT_DEPTH = 3;

    /** Directories never scanned. Hidden directories are skipped by rule; these are the usual large ones. */
    static final Set<String> SKIPPED = Set.of("node_modules", "target", "build");

    /** Reads the remotes of the clone in a directory. Separate from the scan so tests need no git binary. */
    @FunctionalInterface
    public interface RemoteReader {
        List<Remote> read(Path clone);
    }

    /**
     * A local clone with a GitHub remote. {@code remote} is the remote the repository was read from, the first of
     * {@code remotes}, which holds every remote that names a GitHub repository: a fork's clone is a clone of its parent
     * too.
     */
    public record LocalClone(RepoRef repo, Path path, Match remote, List<Match> remotes) {

        public LocalClone {
            remotes = List.copyOf(remotes);
            if (remotes.isEmpty() || !remotes.getFirst().equals(remote)) {
                throw new IllegalArgumentException("The remotes of a clone start with the one it was read from");
            }
        }

        /** A clone with one GitHub remote. */
        public LocalClone(RepoRef repo, Path path, Match remote) {
            this(repo, path, remote, List.of(remote));
        }

        /** Every GitHub repository the remotes name, each once, the one the clone opens on first. */
        public List<RepoRef> repos() {
            return remotes.stream().map(Match::repo).distinct().toList();
        }

        /** Whether a remote of the clone names {@code other}. */
        public boolean names(RepoRef other) {
            return remotes.stream().anyMatch(match -> match.repo().equals(other));
        }
    }

    private static final Duration GIT_TIMEOUT = Duration.ofSeconds(5);

    private final RemoteReader remotes;

    @Inject
    public CloneFinder() {
        this(CloneFinder::gitRemotes);
    }

    public CloneFinder(RemoteReader remotes) {
        this.remotes = remotes;
    }

    /** How this finder reads a clone's remotes. */
    public RemoteReader remotes() {
        return remotes;
    }

    /**
     * Every clone with a GitHub remote under {@code root}, down to {@code maxDepth}. A repository that appears more
     * than once (for example a worktree and its main clone) is listed once, at the path of its main clone when there
     * is one. The result is sorted by repository.
     */
    public List<LocalClone> scan(Path root, int maxDepth) {
        List<LocalClone> found = new ArrayList<>();
        collect(root.toAbsolutePath().normalize(), 0, maxDepth, found);
        // A main clone (.git directory) is kept in preference to a worktree of the same repository
        found.sort((a, b) -> Boolean.compare(!isMainClone(a.path()), !isMainClone(b.path())));
        List<LocalClone> unique = new ArrayList<>();
        for (LocalClone clone : found) {
            if (unique.stream().noneMatch(existing -> existing.repo().equals(clone.repo()))) {
                unique.add(clone);
            }
        }
        unique.sort((a, b) -> a.repo().compareTo(b.repo()));
        return unique;
    }

    /** The clone that {@code start} is in or is, walking up the parents, when its GitHub remote is known. */
    public Optional<LocalClone> enclosing(Path start) {
        Path dir = start.toAbsolutePath().normalize();
        while (dir != null) {
            if (hasGitEntry(dir)) {
                return cloneAt(dir);
            }
            dir = dir.getParent();
        }
        return Optional.empty();
    }

    private void collect(Path dir, int depth, int maxDepth, List<LocalClone> found) {
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (hasGitEntry(dir)) {
            cloneAt(dir).ifPresent(found::add);
        }
        if (depth >= maxDepth) {
            return;
        }
        for (Path child : children(dir)) {
            collect(child, depth + 1, maxDepth, found);
        }
    }

    private Optional<LocalClone> cloneAt(Path dir) {
        List<Match> matches = GitHubRemotes.all(remotes.read(dir));
        if (matches.isEmpty()) {
            return Optional.empty();
        }
        Match chosen = matches.getFirst();
        return Optional.of(new LocalClone(chosen.repo(), dir, chosen, matches));
    }

    /**
     * Where a new clone goes for gh-luna started in {@code root}: {@code root} itself, or, when it is inside a clone,
     * the folder that holds that clone, so a clone never lands inside the one gh-luna runs in. Only the nearest clone
     * counts: a home folder kept in git must not send clones to its parent. From a linked worktree it is the folder that
     * holds its main clone, as gh-luna keeps worktrees in its own data folder.
     */
    public static Path cloneRoot(Path root) {
        Path dir = root.toAbsolutePath().normalize();
        for (Path walk = dir; walk != null; walk = walk.getParent()) {
            if (hasGitEntry(walk)) {
                Path clone = mainClone(walk).orElse(walk);
                return clone.getParent() == null ? dir : clone.getParent();
            }
        }
        return dir;
    }

    /** The main clone of the linked worktree {@code dir}, whose .git file names {@code <clone>/.git/worktrees/<id>}. */
    private static Optional<Path> mainClone(Path dir) {
        Path entry = dir.resolve(".git");
        if (!Files.isRegularFile(entry)) {
            return Optional.empty();
        }
        try {
            String text = Files.readString(entry).strip();
            if (!text.startsWith("gitdir:")) {
                return Optional.empty();
            }
            Path worktrees = dir.resolve(text.substring("gitdir:".length()).strip())
                    .normalize()
                    .getParent();
            return worktrees != null && worktrees.endsWith(Path.of(".git", "worktrees"))
                    ? Optional.ofNullable(worktrees.getParent().getParent())
                    : Optional.empty();
        } catch (IOException | InvalidPathException unreadable) {
            return Optional.empty();
        }
    }

    private static List<Path> children(Path dir) {
        try (Stream<Path> entries = Files.list(dir)) {
            return entries.filter(path -> {
                        String name = path.getFileName().toString();
                        return !name.startsWith(".") && !SKIPPED.contains(name);
                    })
                    .filter(path -> Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            // Unreadable folder: skip it, the rest of the scan still counts
            return List.of();
        }
    }

    private static boolean hasGitEntry(Path dir) {
        return Files.exists(dir.resolve(".git"), LinkOption.NOFOLLOW_LINKS);
    }

    private static boolean isMainClone(Path dir) {
        return Files.isDirectory(dir.resolve(".git"), LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Runs {@code git -C dir remote -v}. Git applies {@code url.<base>.insteadOf} rewrites, which a config read would
     * miss. A folder that is not the top of its own repository has no remotes: a broken {@code .git} makes git walk up
     * to a parent clone, whose remotes would name the wrong folder.
     */
    static List<Remote> gitRemotes(Path clone) {
        return gitRemotes(clone, Map.of());
    }

    static List<Remote> gitRemotes(Path clone, Map<String, String> environment) {
        Map<String, String> git = new HashMap<>(environment);
        git.put("GIT_OPTIONAL_LOCKS", "0");
        try {
            Processes.Result top = Processes.run(
                    List.of("git", "-C", clone.toString(), "rev-parse", "--show-toplevel"),
                    Optional.empty(),
                    git,
                    false,
                    GIT_TIMEOUT);
            if (!top.ok() || !sameFolder(clone, top.output().strip())) {
                return List.of();
            }
            Processes.Result result = Processes.run(
                    List.of("git", "-C", clone.toString(), "remote", "-v"), Optional.empty(), git, false, GIT_TIMEOUT);
            return result.ok() ? parseRemoteVerbose(result.output()) : List.of();
        } catch (IOException e) {
            // git is not installed or did not answer: the clone has no readable remote, so it is not listed
            return List.of();
        }
    }

    /** Whether git's top-level folder is {@code clone} itself, once links (a macOS /tmp, a Windows 8.3 name) resolve. */
    static boolean sameFolder(Path clone, String topLevel) {
        if (topLevel.isEmpty()) {
            return false;
        }
        try {
            return clone.toRealPath().equals(Path.of(topLevel).toRealPath());
        } catch (IOException | InvalidPathException e) {
            return false;
        }
    }

    /**
     * Parses the {@code (fetch)} lines of {@code git remote -v}: {@code origin<TAB>url (fetch)}, and for a partial clone
     * the filter it was made with after them: {@code [blob:none]}.
     */
    static List<Remote> parseRemoteVerbose(String output) {
        List<Remote> remotes = new ArrayList<>();
        for (String line : output.split("\n")) {
            String[] fields = line.strip().split("\\s+");
            if (fields.length >= 3 && fields[2].equals("(fetch)")) {
                remotes.add(new Remote(fields[0], fields[1]));
            }
        }
        return remotes;
    }
}
