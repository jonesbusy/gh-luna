package io.github.jonesbusy.ghluna.repo;

import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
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

    /** A local clone with a GitHub remote. {@code remote} is the remote the repository was read from. */
    public record LocalClone(RepoRef repo, Path path, Match remote) {}

    private static final Duration GIT_TIMEOUT = Duration.ofSeconds(5);

    private final RemoteReader remotes;

    @Inject
    public CloneFinder() {
        this(CloneFinder::gitRemotes);
    }

    public CloneFinder(RemoteReader remotes) {
        this.remotes = remotes;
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
        return GitHubRemotes.choose(remotes.read(dir)).map(match -> new LocalClone(match.repo(), dir, match));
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

    /** Runs {@code git -C dir remote -v}. Git applies {@code url.<base>.insteadOf} rewrites, which a config read would miss. */
    static List<Remote> gitRemotes(Path clone) {
        Process process;
        try {
            process = new ProcessBuilder("git", "-C", clone.toString(), "remote", "-v")
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .redirectInput(ProcessBuilder.Redirect.from(nullDevice()))
                    .start();
        } catch (IOException e) {
            // git is not installed: the clone has no readable remote, so it is not listed
            return List.of();
        }
        try (InputStream out = process.getInputStream()) {
            String output = new String(out.readAllBytes(), StandardCharsets.UTF_8);
            if (!process.waitFor(GIT_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS) || process.exitValue() != 0) {
                process.destroyForcibly();
                return List.of();
            }
            return parseRemoteVerbose(output);
        } catch (IOException e) {
            process.destroyForcibly();
            return List.of();
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            return List.of();
        }
    }

    /** Parses the {@code (fetch)} lines of {@code git remote -v}: {@code origin<TAB>url (fetch)}. */
    static List<Remote> parseRemoteVerbose(String output) {
        List<Remote> remotes = new ArrayList<>();
        for (String line : output.split("\n")) {
            String[] fields = line.strip().split("\\s+");
            if (fields.length == 3 && fields[2].equals("(fetch)")) {
                remotes.add(new Remote(fields[0], fields[1]));
            }
        }
        return remotes;
    }

    private static java.io.File nullDevice() {
        return new java.io.File(System.getProperty("os.name", "").startsWith("Windows") ? "NUL" : "/dev/null");
    }
}
