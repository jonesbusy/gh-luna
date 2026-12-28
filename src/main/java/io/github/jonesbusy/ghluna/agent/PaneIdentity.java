package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The launch details Herdr keeps for the lifetime of a pane. Never include a prompt or answer. */
record PaneIdentity(AgentTask task, boolean write, Optional<String> checkout) {
    PaneIdentity(AgentTask task, boolean write) {
        this(task, write, Optional.empty());
    }

    static PaneIdentity writable(AgentTask task) throws IOException {
        return new PaneIdentity(task, true, Optional.of(checkoutId(task.folder())));
    }

    // A branch switch leaves the linked worktree's .git file intact. Git recreates it on worktree add.
    private static String checkoutId(Path folder) throws IOException {
        var file = Files.readAttributes(folder.resolve(".git"), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!file.isRegularFile()) throw new IOException("Expected a linked worktree in " + folder);
        return file.fileKey() + "/" + file.creationTime();
    }

    void verifyCheckout(Path folder) throws IOException {
        if (!folder.equals(task.folder())
                || checkout.isPresent() && !checkout.get().equals(checkoutId(folder))) {
            throw new IOException("Worktree changed in " + folder + ". Press t to check the task in Herdr");
        }
    }

    static PaneIdentity question(AgentSubject subject, Path folder, AgentKind kind, String session) {
        return new PaneIdentity(
                new AgentTask(UUID.randomUUID(), subject.repo(), folder, kind, session, subject.context()), false);
    }

    Path folder() {
        return write ? task.folder() : task.source();
    }

    /** Before the thread Codex still has to show, or alone for a new one. No session id has it, so older versions refuse. */
    private static final String PENDING = "?";

    /** W1 assumes a sibling checkout, W2 stores its path and W3 also identifies its .git file. */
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
                (tab.awaitingThread() ? PENDING : "") + tab.thread().orElse("")));
        boolean placed = checkout.isPresent() || write && !task.besideClone();
        if (placed) {
            fields.add(task.folder().toString());
        }
        checkout.ifPresent(fields::add);
        String data = String.join("\0", fields);
        return (checkout.isPresent() ? "W3." : placed ? "W2." : write ? "W1." : "R1.")
                + Base64.getUrlEncoder().withoutPadding().encodeToString(data.getBytes(StandardCharsets.UTF_8));
    }

    record Bound(PaneIdentity identity, Tab tab) {}

    static Bound decode(Tab tab) throws IOException {
        String token = tab.owner().orElseThrow();
        boolean stamped = token.startsWith("W3.");
        boolean placed = stamped || token.startsWith("W2.");
        if (!placed && !token.startsWith("W1.") && !token.startsWith("R1.")) throw new IOException("Missing task mode");
        String[] fields =
                new String(Base64.getUrlDecoder().decode(token.substring(3)), StandardCharsets.UTF_8).split("\0", -1);
        if (fields.length != (stamped ? 11 : placed ? 10 : 9)) throw new IOException("Incomplete pane identity");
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
        PaneIdentity identity = new PaneIdentity(
                task, placed || token.startsWith("W1."), stamped ? Optional.of(fields[10]) : Optional.empty());
        if (task.kind().namesItsSessions()) {
            boolean pending = fields[8].startsWith(PENDING);
            String thread = pending ? fields[8].substring(PENDING.length()) : fields[8];
            boolean fresh = pending && thread.isEmpty();
            if (!fresh) {
                task.kind().resuming(thread);
            }
            tab = pending ? tab.awaiting(fresh ? Optional.empty() : Optional.of(thread)) : tab.showing(thread);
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
