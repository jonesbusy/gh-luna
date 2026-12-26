package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.UUID;

/** A conversation identity independent of process-local run numbers. Only Write uses its branch and worktree. */
public record AgentTask(UUID key, RepoRef repo, Path source, AgentKind kind, String session, String context) {

    public static AgentTask plan(RepoRef repo, Path source, AgentKind kind, String context) {
        return new AgentTask(UUID.randomUUID(), repo, source, kind, kind.newSession(), context);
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

    public Path folder() {
        return source.resolveSibling("luna-" + id());
    }
}
