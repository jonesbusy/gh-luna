package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.UUID;

/** One writable checkout. Its name is independent of the model's process-local run numbers. */
public record AgentTask(UUID key, RepoRef repo, Path source, AgentKind kind, String session, String context) {
    public static AgentTask plan(RepoRef repo, Path source, AgentKind kind, String context) {
        return new AgentTask(UUID.randomUUID(), repo, source, kind, kind.newSession(), context);
    }

    public String id() {
        return key.toString();
    }

    public String branch() {
        return "luna/" + id();
    }

    public Path folder() {
        return source.resolveSibling("luna-" + id());
    }
}
