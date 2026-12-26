package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

/** Local receipts bind Herdr's opaque ownership tokens to checkouts. No prompt or answer is saved here. */
public final class AgentTasks {
    private final Git git;
    private final AgentTrust trust;
    private final Agents agents;
    private final Path directory;

    public AgentTasks(Git git, AgentTrust trust, Agents agents) {
        this.git = git;
        this.trust = trust;
        this.agents = agents;
        directory = trust.tasks();
    }

    public record Saved(AgentTask task, Optional<Tab> tab, String status) {}

    public AgentTrust.Inspection prepare(AgentTask task, String base) throws IOException {
        trust.require(task.source());
        Files.createDirectories(directory);
        git.addTask(task.source(), task.folder(), task.branch(), base);
        git.verifyTask(task.source(), task.folder(), task.branch());
        save(task, Optional.empty(), "prepared");
        return trust.inherit(task.source(), trust.inspect(task.folder()));
    }

    // Another Luna may have recovered a prepared task while this process is asking for trust.
    // Synchronized, as clean is: a file lock fails, rather than waits, when this process holds it already.
    private synchronized void transition(AgentTask task, String next, String... allowed) throws IOException {
        try (var channel = FileChannel.open(
                        directory.resolve(".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                var lock = channel.lock()) {
            require(task, allowed);
            save(task, Optional.empty(), next);
        }
    }

    public Agents.Opened launch(AgentTask task) throws IOException {
        git.verifyTask(task.source(), task.folder(), task.branch());
        trust.require(task.folder());
        transition(task, "starting", "prepared");
        try {
            Agents.Opened opened = agents.delegate(task);
            save(task, Optional.of(opened.tab()), "open");
            return opened;
        } catch (IOException failure) {
            save(task, Optional.empty(), "failed");
            throw failure;
        }
    }

    public void closed(Tab tab) throws IOException {
        AgentTask task = read(directory.resolve(
                        UUID.fromString(tab.owner().orElseThrow()).toString()))
                .task();
        Saved saved = require(task, "open");
        if (!saved.tab().equals(Optional.of(tab))) throw new IOException("Task pane changed");
        save(task, Optional.empty(), "closed");
    }

    /** Forget the run only. The worktrees screen owns removal of the checkout. */
    public synchronized void clean(AgentTask task) throws IOException {
        Path receipt = directory.resolve(task.id());
        if (Files.notExists(receipt)) return;
        try (var channel = FileChannel.open(
                        directory.resolve(".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                var lock = channel.lock()) {
            if (!read(receipt).task().equals(task)) throw new IOException("Task changed");
            Files.delete(receipt);
        }
    }

    private Saved require(AgentTask task, String... allowed) throws IOException {
        Saved saved = read(directory.resolve(task.id()));
        if (!task.equals(saved.task()) || !List.of(allowed).contains(saved.status()))
            throw new IOException("Task changed or may still be active");
        return saved;
    }

    public List<Saved> recover() throws IOException {
        if (!agents.tabs() || Files.notExists(directory)) return List.of();
        List<Saved> result = new ArrayList<>();
        Map<Tab, Tab.Look> owned = null;
        try (var files = Files.list(directory)) {
            for (Path file : files.filter(p -> p.getFileName().toString().matches("[a-f0-9-]{36}"))
                    .toList()) {
                Saved saved;
                try {
                    saved = read(file);
                } catch (IOException | IllegalArgumentException invalid) {
                    continue;
                }
                if (saved.tab().isPresent()) {
                    Tab tab = saved.tab().get();
                    Tab.Look look;
                    if (tab.thread().isPresent()) {
                        try {
                            look = agents.tabState(tab, saved.task().folder());
                            if (look.state() == Tab.State.GONE) look = null;
                        } catch (IOException unverified) {
                            // A lost Codex pane must not hide the other saved tasks.
                            look = null;
                        }
                    } else {
                        if (owned == null) owned = agents.owned(saved.task().folder());
                        look = owned.get(tab);
                    }
                    saved = look == null
                            ? new Saved(saved.task(), Optional.empty(), "unknown")
                            : new Saved(
                                    saved.task(),
                                    saved.tab(),
                                    look.working() ? "working" : look.state().name());
                }
                result.add(saved);
            }
        }
        return List.copyOf(result);
    }

    private Saved read(Path file) throws IOException {
        Properties p = new Properties();
        try (var input = Files.newInputStream(file)) {
            p.load(input);
        }
        AgentTask task = new AgentTask(
                UUID.fromString(file.getFileName().toString()),
                RepoRef.parse(p.getProperty("repo")).orElseThrow(() -> new IOException("Missing task repository")),
                Path.of(p.getProperty("source", "")),
                AgentKind.valueOf(p.getProperty("kind", "")),
                p.getProperty("session", ""),
                p.getProperty("context", ""));
        if (!task.source().isAbsolute()) throw new IOException("Invalid task folder");
        task.kind().writable(task.session());
        Optional<Tab> tab = Optional.ofNullable(p.getProperty("pane"))
                .map(id -> new Tab(id, p.getProperty("terminal"), p.getProperty("name"), Optional.of(task.id())));
        if (task.kind().namesItsSessions() && tab.isPresent()) {
            String thread = p.getProperty("thread", "");
            task.kind().resuming(thread);
            tab = Optional.of(tab.get().showing(thread));
        }
        return new Saved(task, tab, p.getProperty("status", "unknown"));
    }

    private void save(AgentTask task, Optional<Tab> tab, String status) throws IOException {
        Properties p = new Properties();
        p.setProperty("repo", task.repo().fullName());
        p.setProperty("source", task.source().toString());
        p.setProperty("kind", task.kind().name());
        p.setProperty("session", task.session());
        p.setProperty("context", task.context());
        p.setProperty("status", status);
        tab.ifPresent(t -> {
            p.setProperty("pane", t.pane());
            p.setProperty("terminal", t.terminal());
            p.setProperty("name", t.name());
            t.thread().ifPresent(thread -> p.setProperty("thread", thread));
        });
        Path temp = Files.createTempFile(directory, "task", ".tmp");
        try (var output = Files.newOutputStream(temp)) {
            p.store(output, null);
        }
        Files.move(
                temp,
                directory.resolve(task.id()),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE);
    }
}
