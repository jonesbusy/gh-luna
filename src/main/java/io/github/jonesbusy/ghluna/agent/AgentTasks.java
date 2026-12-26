package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.process.WholeFile;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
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

    /** What a receipt says last of its task. */
    public enum Status {
        PREPARED,
        STARTING,
        OPEN,
        FAILED,
        CLOSED,
        /** A pane that could not be verified, or a word this version does not write. */
        UNKNOWN;

        public String word() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Status of(String word) {
            return Arrays.stream(values())
                    .filter(each -> each.word().equals(word))
                    .findFirst()
                    .orElse(UNKNOWN);
        }
    }

    /** An open tab, and how its agent stands. */
    public record Live(Tab tab, Tab.Look look) {}

    /** A task as its receipt holds it. {@code live} is there only for a pane verified as gh-luna's. */
    public record Saved(AgentTask task, Status status, Optional<Live> live) {}

    private record Receipt(AgentTask task, Optional<Tab> tab, Status status) {}

    /** Creates the checkout of {@code task} from {@code base}, and says whether agents may run in it. Blocking. */
    public AgentTrust.Inspection prepare(AgentTask task, String base) throws IOException {
        trust.require(task.source());
        Files.createDirectories(directory);
        git.addTask(task.source(), task.folder(), task.branch(), base);
        git.verifyTask(task.source(), task.folder(), task.branch());
        save(task, Optional.empty(), Status.PREPARED);
        return trust.inherit(task.source(), trust.inspect(task.folder()));
    }

    @FunctionalInterface
    private interface Change {
        void run() throws IOException;
    }

    // Another Luna may have recovered a prepared task while this process is asking for trust.
    // Synchronized: a file lock fails, rather than waits, when this process holds it already.
    private synchronized void locked(Change change) throws IOException {
        try (var channel = FileChannel.open(
                        directory.resolve(".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                var _ = channel.lock()) {
            change.run();
        }
    }

    /** Starts the agent of a prepared task in a tab of its checkout. Blocking, for as long as the agent starts. */
    public Agents.Opened launch(AgentTask task) throws IOException {
        git.verifyTask(task.source(), task.folder(), task.branch());
        trust.require(task.folder());
        locked(() -> {
            require(task, Status.PREPARED);
            save(task, Optional.empty(), Status.STARTING);
        });
        try {
            Agents.Opened opened = agents.delegate(task);
            save(task, Optional.of(opened.tab()), Status.OPEN);
            return opened;
        } catch (IOException failure) {
            try {
                save(task, Optional.empty(), Status.FAILED);
            } catch (IOException unsaved) {
                failure.addSuppressed(unsaved);
            }
            throw failure;
        }
    }

    /** Notes that the tab of a write task was closed. */
    public void closed(Tab tab) throws IOException {
        AgentTask task = read(directory.resolve(
                        UUID.fromString(tab.owner().orElseThrow()).toString()))
                .task();
        if (!require(task, Status.OPEN).tab().equals(Optional.of(tab))) {
            throw new IOException("Task pane changed");
        }
        save(task, Optional.empty(), Status.CLOSED);
    }

    /** Forget the run only. The worktrees screen owns removal of the checkout. */
    public void clean(AgentTask task) throws IOException {
        Path receipt = directory.resolve(task.id());
        if (Files.notExists(receipt)) {
            return;
        }
        locked(() -> {
            // Another Luna may have removed it while this one waited for the lock
            if (Files.notExists(receipt)) {
                return;
            }
            if (!read(receipt).task().equals(task)) {
                throw new IOException("Task changed");
            }
            Files.delete(receipt);
        });
    }

    private Receipt require(AgentTask task, Status expected) throws IOException {
        Receipt receipt = read(directory.resolve(task.id()));
        if (!task.equals(receipt.task()) || receipt.status() != expected) {
            throw new IOException("Task changed or may still be active");
        }
        return receipt;
    }

    /** The tasks with a receipt, each with its pane when that is still the one gh-luna opened. Blocking. */
    public List<Saved> recover() throws IOException {
        if (!agents.tabs() || Files.notExists(directory)) {
            return List.of();
        }
        List<Saved> result = new ArrayList<>();
        Map<Tab, Tab.Look> owned = null;
        try (var files = Files.list(directory)) {
            for (Path file : files.filter(p -> p.getFileName().toString().matches("[a-f0-9-]{36}"))
                    .toList()) {
                Receipt receipt;
                try {
                    receipt = read(file);
                } catch (IOException | IllegalArgumentException invalid) {
                    continue;
                }
                AgentTask task = receipt.task();
                if (receipt.tab().isEmpty()) {
                    result.add(new Saved(task, receipt.status(), Optional.empty()));
                    continue;
                }
                Tab tab = receipt.tab().get();
                Optional<Tab.Look> look;
                if (tab.thread().isPresent()) {
                    look = threadLook(tab, task.folder());
                } else {
                    if (owned == null) {
                        owned = agents.owned(task.folder());
                    }
                    look = Optional.ofNullable(owned.get(tab));
                }
                result.add(new Saved(
                        task,
                        look.isPresent() ? receipt.status() : Status.UNKNOWN,
                        look.map(stands -> new Live(tab, stands))));
            }
        }
        return List.copyOf(result);
    }

    /** How the Codex pane of a task stands, empty once it is gone. A lost one must not hide the other tasks. */
    private Optional<Tab.Look> threadLook(Tab tab, Path folder) {
        try {
            return Optional.of(agents.tabState(tab, folder)).filter(look -> look.state() != Tab.State.GONE);
        } catch (IOException unverified) {
            return Optional.empty();
        }
    }

    private Receipt read(Path file) throws IOException {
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
        if (!task.source().isAbsolute()) {
            throw new IOException("Invalid task folder");
        }
        task.kind().writable(task.session());
        Optional<Tab> tab = Optional.ofNullable(p.getProperty("pane"))
                .map(id -> new Tab(id, p.getProperty("terminal"), p.getProperty("name"), Optional.of(task.id())));
        if (task.kind().namesItsSessions() && tab.isPresent()) {
            String thread = p.getProperty("thread", "");
            task.kind().resuming(thread);
            tab = Optional.of(tab.get().showing(thread));
        }
        return new Receipt(task, tab, Status.of(p.getProperty("status", "")));
    }

    private void save(AgentTask task, Optional<Tab> tab, Status status) throws IOException {
        Properties p = new Properties();
        p.setProperty("repo", task.repo().fullName());
        p.setProperty("source", task.source().toString());
        p.setProperty("kind", task.kind().name());
        p.setProperty("session", task.session());
        p.setProperty("context", task.context());
        p.setProperty("status", status.word());
        tab.ifPresent(t -> {
            p.setProperty("pane", t.pane());
            p.setProperty("terminal", t.terminal());
            p.setProperty("name", t.name());
            t.thread().ifPresent(thread -> p.setProperty("thread", thread));
        });
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        p.store(content, null);
        WholeFile.write(directory.resolve(task.id()), "task", content.toByteArray());
    }
}
