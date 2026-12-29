package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.git.WorktreeFolders;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

/**
 * A conversation identity independent of process-local run numbers. Only Write uses its branch and worktree.
 *
 * @param folder the worktree of a Write task
 */
public record AgentTask(
        UUID key, RepoRef repo, Path source, AgentKind kind, String session, String context, Path folder) {

    /** A question, which has no worktree, or a Write task of an older gh-luna, whose worktree is beside the clone. */
    AgentTask(UUID key, RepoRef repo, Path source, AgentKind kind, String session, String context) {
        this(key, repo, source, kind, session, context, beside(source, key));
    }

    public static AgentTask plan(RepoRef repo, Path source, AgentKind kind, String context, WorktreeFolders worktrees) {
        UUID key = UUID.randomUUID();
        Path folder = worktrees.of(source).resolve(name(key));
        return new AgentTask(key, repo, source, kind, kind.newSession(), context, folder);
    }

    /** This task with its worktree in {@code folder}. */
    AgentTask in(Path folder) {
        return new AgentTask(key, repo, source, kind, session, context, folder);
    }

    public String id() {
        return key.toString();
    }

    /** What the task is, for a title: {@code Write PR #12}, or {@code Write} alone when it is about the repository. */
    public String label() {
        return context.isEmpty() ? "Write" : "Write " + context;
    }

    public String branch() {
        return "luna/" + id();
    }

    /** Whether its worktree is beside the clone, where an older gh-luna created it. */
    boolean besideClone() {
        return folder.equals(beside(source, key));
    }

    private static Path beside(Path source, UUID key) {
        return source.resolveSibling(name(key));
    }

    private static final String PREFIX = "luna-";

    private static String name(UUID key) {
        return PREFIX + key;
    }

    /** The worktree of a Write task that {@code folder} is or is in, by its name alone; empty once it is gone. */
    static Optional<Path> worktreeAround(Path folder) {
        for (Path at = folder.toAbsolutePath().normalize(); at != null; at = at.getParent()) {
            // Only a linked worktree has a file there
            if (named(at) && Files.isRegularFile(at.resolve(".git"), LinkOption.NOFOLLOW_LINKS)) {
                return Optional.of(at);
            }
        }
        return Optional.empty();
    }

    private static boolean named(Path folder) {
        String name = folder.getFileName() == null ? "" : folder.getFileName().toString();
        if (!name.startsWith(PREFIX)) {
            return false;
        }
        try {
            return name(UUID.fromString(name.substring(PREFIX.length()))).equals(name);
        } catch (IllegalArgumentException another) {
            return false;
        }
    }
}
