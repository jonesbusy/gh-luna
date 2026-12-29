package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.process.Executables;
import io.github.jonesbusy.ghluna.process.LiveCommand;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** One local follower of a Copilot cloud session. Stopping it never changes the task on GitHub. */
final class CloudLogs {
    static final int MAX_LINES = 300;
    static final int MAX_CHARS = 1024;

    private static final Duration PROBE = Duration.ofSeconds(15);
    private static final Pattern SESSION = Pattern.compile("(?i)[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}");
    private static final Pattern TOKEN = Pattern.compile("(?:gh[pousr]_|github_pat_)[A-Za-z0-9_]+");
    private static final Set<String> WITHHELD =
            Set.of("GH_DEBUG", "DEBUG", "GH_FORCE_TTY", "GH_REPO", "CLICOLOR_FORCE");
    private static final Map<String, String> ENVIRONMENT = Map.of(
            "GH_HOST",
            "github.com",
            "GH_PROMPT_DISABLED",
            "1",
            "GH_NO_UPDATE_NOTIFIER",
            "1",
            "NO_COLOR",
            "1",
            "GH_PAGER",
            "");
    private static final String UNAVAILABLE =
            "Session logs need gh with agent-task view --log --follow. Press o to open GitHub.";

    private final Supplier<String> executable;
    private final Path directory;
    private final Duration timeout;
    private volatile boolean stopped;
    private volatile LiveCommand active;

    CloudLogs() {
        this(
                () -> Executables.onPath("gh", System.getenv("PATH"), Executables.windows())
                        .map(Path::toString)
                        .orElse(""),
                Path.of(System.getProperty("user.home")),
                Duration.ofMinutes(15));
    }

    CloudLogs(Supplier<String> executable, Path directory, Duration timeout) {
        this.executable = executable;
        this.directory = directory;
        this.timeout = timeout;
    }

    /** gh also accepts branch names and PR numbers. Only an exact session UUID is unambiguous. */
    static boolean validSession(String id) {
        return id != null && SESSION.matcher(id).matches();
    }

    void stop() {
        stopped = true;
        LiveCommand running = active;
        if (running != null) {
            running.stop();
        }
    }

    /** Blocking. Verifies the CLI account and the session before sending bounded snapshots to the screen. */
    void follow(RepoRef repo, String taskId, String sessionId, String login, Consumer<List<String>> snapshot)
            throws IOException {
        if (stopped) {
            return;
        }
        String gh = executable.get();
        if (gh.isBlank()) {
            throw new IOException(UNAVAILABLE);
        }
        if (!validSession(sessionId) || login.isBlank()) {
            throw new IOException("Cannot verify this session or account. Press o to open GitHub.");
        }
        StringBuilder help = new StringBuilder();
        if (!run(
                List.of(gh, "agent-task", "view", "--help"),
                PROBE,
                line -> {
                    if (help.length() < 8192) {
                        help.append(line, 0, Math.min(8192 - help.length(), line.length()))
                                .append('\n');
                    }
                },
                UNAVAILABLE)) {
            return;
        }
        if (help.indexOf("--log") < 0 || help.indexOf("--follow") < 0) {
            throw new IOException(UNAVAILABLE);
        }
        String account = "Sign in to gh with the same GitHub account. Press o to open GitHub.";
        if (!login.equalsIgnoreCase(
                probe(List.of(gh, "api", "--hostname", "github.com", "user", "--jq", ".login"), account))) {
            throw new IOException(account);
        }
        List<String> view = List.of(gh, "agent-task", "view", sessionId, "--repo", "github.com/" + repo.fullName());
        verifySession(gh, view, repo, taskId, sessionId);

        List<String> command = new ArrayList<>(view);
        command.addAll(List.of("--log", "--follow"));
        Tail tail = new Tail();
        try (var batches =
                Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().factory())) {
            batches.scheduleWithFixedDelay(() -> tail.publish(snapshot), 150, 150, TimeUnit.MILLISECONDS);
            run(command, timeout, tail::add, UNAVAILABLE);
        } finally {
            tail.publish(snapshot);
        }
    }

    private void verifySession(String gh, List<String> view, RepoRef repo, String taskId, String sessionId)
            throws IOException {
        List<String> metadata = new ArrayList<>(view);
        metadata.addAll(List.of(
                "--json",
                "id,repository",
                "--jq",
                ".id + \" \" + (if .repository == null then \"-\" else .repository end)"));
        String failure = "gh could not verify this session and repository. Press o to open GitHub.";
        String identity = probe(metadata, failure);
        // gh 2.108 can return a null repository even when the task names it by ID.
        if ((sessionId + " -").equalsIgnoreCase(identity) && validSession(taskId)) {
            String query = "select(.id == \"" + taskId + "\" and any(.sessions[]; .id == \"" + sessionId
                    + "\")) | .repository.id";
            String repoId = probe(
                    List.of(
                            gh,
                            "api",
                            "--hostname",
                            "github.com",
                            "agents/tasks/" + taskId,
                            "-H",
                            "X-GitHub-Api-Version: 2026-03-10",
                            "--jq",
                            query),
                    failure);
            if (!repoId.matches("[1-9][0-9]*")
                    || !repoId.equals(probe(
                            List.of(gh, "api", "--hostname", "github.com", "repos/" + repo.fullName(), "--jq", ".id"),
                            failure))) {
                throw new IOException(failure);
            }
        } else if (!(sessionId + " " + repo.fullName()).equalsIgnoreCase(identity)) {
            throw new IOException(failure);
        }
    }

    private String probe(List<String> args, String failure) throws IOException {
        List<String> lines = new ArrayList<>();
        if (!run(
                args,
                PROBE,
                line -> {
                    if (lines.size() < 2) {
                        lines.add(line.length() > 512 ? "" : line);
                    }
                },
                failure)) {
            return "";
        }
        if (lines.size() != 1) {
            throw new IOException(failure);
        }
        return lines.getFirst();
    }

    private boolean run(List<String> args, Duration deadline, Consumer<String> output, String failure)
            throws IOException {
        if (stopped) {
            return false;
        }
        var request = new LiveCommand.Request(args, directory, ENVIRONMENT, WITHHELD::contains, "", deadline);
        LiveCommand command;
        try {
            command = LiveCommand.start(request, output);
        } catch (IOException unavailable) {
            throw new IOException(UNAVAILABLE);
        }
        active = command;
        if (stopped) {
            command.stop();
        }
        LiveCommand.Ending ending = command.await();
        active = null;
        if (stopped || ending.end() == LiveCommand.End.STOPPED) {
            return false;
        }
        if (ending.end() == LiveCommand.End.TIMED_OUT) {
            throw new IOException("The local log follower timed out. Press o to open GitHub.");
        }
        // Both stderr and stdout can include private session content. Neither belongs in diagnostics.
        if (ending.end() != LiveCommand.End.FINISHED || ending.exitCode() != 0) {
            throw new IOException(failure);
        }
        return true;
    }

    private final class Tail {
        private final ArrayDeque<String> lines = new ArrayDeque<>();
        private boolean changed;

        synchronized void add(String line) {
            String safe = TOKEN.matcher(TerminalText.withoutEscapes(line)).replaceAll("***");
            if (safe.length() > MAX_CHARS) {
                int end = MAX_CHARS - 1;
                if (Character.isHighSurrogate(safe.charAt(end - 1))) {
                    end--;
                }
                safe = safe.substring(0, end) + "…";
            }
            if (lines.size() == MAX_LINES) {
                lines.removeFirst();
            }
            lines.addLast(safe);
            changed = true;
        }

        synchronized void publish(Consumer<List<String>> snapshot) {
            if (changed && !stopped) {
                changed = false;
                snapshot.accept(List.copyOf(lines));
            }
        }
    }
}
