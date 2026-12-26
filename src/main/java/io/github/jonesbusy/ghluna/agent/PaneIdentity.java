package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/** The launch details Herdr keeps for the lifetime of a pane. Never include a prompt or answer. */
record PaneIdentity(AgentTask task, boolean write) {
    static PaneIdentity question(AgentSubject subject, Path folder, AgentKind kind, String session) {
        return new PaneIdentity(
                new AgentTask(UUID.randomUUID(), subject.repo(), folder, kind, session, subject.context()), false);
    }

    Path folder() {
        return write ? task.folder() : task.source();
    }

    /** {@code W2} adds the worktree to {@code W1}, the form of an older gh-luna, whose worktree is beside the clone. */
    String encode(Tab tab) {
        List<String> fields = new ArrayList<>(List.of(
                task.id(),
                task.repo().fullName(),
                task.source().toString(),
                task.kind().name(),
                task.session(),
                task.context(),
                tab.pane(),
                tab.terminal(),
                tab.thread().orElse("")));
        boolean placed = write && !task.besideClone();
        if (placed) {
            fields.add(task.folder().toString());
        }
        String data = String.join("\0", fields);
        return (placed ? "W2." : write ? "W1." : "R1.")
                + Base64.getUrlEncoder().withoutPadding().encodeToString(data.getBytes(StandardCharsets.UTF_8));
    }

    record Bound(PaneIdentity identity, Tab tab) {}

    static Bound decode(Tab tab) throws IOException {
        String token = tab.owner().orElseThrow();
        boolean placed = token.startsWith("W2.");
        if (!placed && !token.startsWith("W1.") && !token.startsWith("R1.")) throw new IOException("Missing task mode");
        String[] fields =
                new String(Base64.getUrlDecoder().decode(token.substring(3)), StandardCharsets.UTF_8).split("\0", -1);
        if (fields.length != (placed ? 10 : 9)) throw new IOException("Incomplete pane identity");
        AgentTask task = new AgentTask(
                UUID.fromString(fields[0]),
                RepoRef.parse(fields[1]).orElseThrow(() -> new IOException("Missing repository")),
                Path.of(fields[2]),
                AgentKind.valueOf(fields[3]),
                fields[4],
                fields[5]);
        if (placed) {
            task = task.in(Path.of(fields[9]));
        }
        task.kind().resuming(task.session());
        PaneIdentity identity = new PaneIdentity(task, placed || token.startsWith("W1."));
        if (task.kind().namesItsSessions()) {
            task.kind().resuming(fields[8]);
            tab = tab.showing(fields[8]);
        }
        if (!task.source().isAbsolute()
                || task.source().getParent() == null
                || !task.source().normalize().equals(task.source())
                || !task.folder().isAbsolute()
                || !task.folder().normalize().equals(task.folder())
                || !Herdr.name(task.kind(), task.session()).equals(tab.name())
                || !identity.encode(tab).equals(token)) throw new IOException("Task identity changed");
        return new Bound(identity, tab);
    }
}
