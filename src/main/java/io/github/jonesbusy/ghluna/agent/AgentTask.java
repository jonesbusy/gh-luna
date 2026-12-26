package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.git.WorktreeFolders;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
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

    private static String name(UUID key) {
        return "luna-" + key;
    }
}
