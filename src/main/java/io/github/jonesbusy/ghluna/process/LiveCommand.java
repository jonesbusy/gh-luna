package io.github.jonesbusy.ghluna.process;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * A command that runs for a while: it takes text on its standard input, gives its lines as they arrive, and ends by
 * itself, at its deadline, or when {@link #stop} is called. Stopping it stops its child processes too, and so does the
 * end of gh-luna. Several can run at once. {@link Processes} runs the short ones.
 */
public final class LiveCommand {

    /** The longest line passed on, in characters: a longer one is dropped rather than held in memory. */
    static final int MAX_LINE = 4 * 1024 * 1024;

    /** How much of the error output is kept, in characters: enough to tell why a command refused to start. */
    static final int MAX_ERRORS = 8 * 1024;

    private static final Set<LiveCommand> RUNNING = ConcurrentHashMap.newKeySet();

    /** Set once gh-luna ends: a command started at the same moment is stopped as well. */
    private static volatile boolean ending;

    /** Set with the first command. Not a static initializer: the native build would run it, and lose the hook. */
    private static final AtomicBoolean HOOKED = new AtomicBoolean();

    /**
     * What to run.
     *
     * @param directory the folder it works in
     * @param environment variables set over those of gh-luna
     * @param withheld the names of gh-luna's own variables that the command must not get
     * @param input its whole standard input
     * @param held whether its input stays open after that, until {@link LiveCommand#endInput}: some commands leave
     *     without an answer once it closes
     */
    public record Request(
            List<String> command,
            Path directory,
            Map<String, String> environment,
            Predicate<String> withheld,
            String input,
            boolean held,
            Duration timeout) {

        public Request(
                List<String> command,
                Path directory,
                Map<String, String> environment,
                Predicate<String> withheld,
                String input,
                Duration timeout) {
            this(command, directory, environment, withheld, input, false, timeout);
        }

        public Request {
            if (command.isEmpty()) {
                throw new IllegalArgumentException("No command");
            }
            command = List.copyOf(command);
            environment = Map.copyOf(environment);
        }
    }

    public enum End {
        FINISHED,
        STOPPED,
        TIMED_OUT,
        /** The consumer of its lines failed, and it was stopped. */
        BROKEN
    }

    /**
     * How the command ended.
     *
     * @param exitCode its exit code, which means something only when it {@link End#FINISHED finished}
     * @param errors the start of its error output, which may hold anything: never show it as it is
     */
    public record Ending(End end, int exitCode, String errors) {}

    private final Process process;
    private final CompletableFuture<Void> stopAsked = new CompletableFuture<>();
    private final CompletableFuture<Ending> ended = new CompletableFuture<>();
    private final Object delivery = new Object();
    private boolean silent;
    private volatile boolean broken;

    private LiveCommand(Process process) {
        this.process = process;
    }

    /**
     * Starts the command and returns at once. {@code lines} gets each line of its output on another thread, in order,
     * and none once it was stopped; it must return quickly. A failure in it stops the command.
     *
     * @throws IOException when the command cannot start
     */
    public static LiveCommand start(Request request, Consumer<String> lines) throws IOException {
        try {
            if (!HOOKED.getAndSet(true)) {
                Runtime.getRuntime().addShutdownHook(new Thread(LiveCommand::endAll, "gh-luna-stop-commands"));
            }
        } catch (IllegalStateException closing) {
            throw new IOException("gh-luna is closing", closing);
        }
        ProcessBuilder builder = new ProcessBuilder(Executables.resolve(request.command(), request.environment()))
                .directory(request.directory().toFile());
        environment(builder.environment(), request, Executables.windows());
        LiveCommand command = new LiveCommand(builder.start());
        RUNNING.add(command);
        if (ending) {
            command.stop();
        }
        command.supervise(request, lines);
        return command;
    }

    static void environment(Map<String, String> inherited, Request request, boolean windows) {
        inherited.keySet().removeIf(request.withheld());
        if (windows) {
            // Path and PATH are one variable there, but two keys in this map
            inherited
                    .keySet()
                    .removeIf(name -> request.environment().keySet().stream().anyMatch(name::equalsIgnoreCase));
        }
        inherited.putAll(request.environment());
        Processes.withoutGitRepository(inherited);
    }

    private void supervise(Request request, Consumer<String> lines) {
        CompletableFuture<Void> output = new CompletableFuture<>();
        CompletableFuture<String> errors = new CompletableFuture<>();
        Thread.startVirtualThread(() -> feed(request));
        Thread.startVirtualThread(() -> {
            try {
                readLines(lines);
            } finally {
                output.complete(null);
            }
        });
        Thread.startVirtualThread(() -> errors.complete(readErrors(process.getErrorStream())));
        Thread.startVirtualThread(() -> {
            End end = waitFor(request.timeout());
            if (end != End.FINISHED) {
                silence();
                Processes.stop(process);
            }
            // A child that keeps the output open must not hold the end back
            within(output);
            silence();
            if (broken) {
                end = End.BROKEN;
            }
            String said = within(errors).orElse("");
            RUNNING.remove(this);
            ended.complete(new Ending(end, process.isAlive() ? -1 : process.exitValue(), said));
        });
    }

    private End waitFor(Duration timeout) {
        try {
            CompletableFuture.anyOf(process.onExit(), stopAsked).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            return stopAsked.isDone() ? End.STOPPED : End.FINISHED;
        } catch (TimeoutException late) {
            return End.TIMED_OUT;
        } catch (InterruptedException | ExecutionException unexpected) {
            return End.STOPPED;
        }
    }

    private static <T> Optional<T> within(CompletableFuture<T> read) {
        try {
            return Optional.ofNullable(read.get(Processes.GRACE.toMillis(), TimeUnit.MILLISECONDS));
        } catch (TimeoutException | InterruptedException | ExecutionException notRead) {
            return Optional.empty();
        }
    }

    /** Asks the command and its children to stop, and returns at once. It does nothing once the command ended. */
    public void stop() {
        stopAsked.complete(null);
    }

    /** Waits for the end, which always comes: the deadline sees to it. */
    public Ending await() {
        return ended.join();
    }

    /** Stops every command that still runs, side by side, and waits until they are gone. */
    public static void stopAll() {
        List<LiveCommand> running = List.copyOf(RUNNING);
        running.forEach(LiveCommand::stop);
        CompletableFuture.allOf(running.stream().map(command -> command.ended).toArray(CompletableFuture[]::new))
                .completeOnTimeout(null, 3, TimeUnit.SECONDS)
                .join();
    }

    private static void endAll() {
        ending = true;
        stopAll();
    }

    private void silence() {
        synchronized (delivery) {
            silent = true;
        }
    }

    private void feed(Request request) {
        try {
            OutputStream in = process.getOutputStream();
            in.write(request.input().getBytes(StandardCharsets.UTF_8));
            in.flush();
        } catch (IOException closed) {
            // The command ended, or does not read its input: its exit code and its output tell what happened
        }
        if (!request.held()) {
            endInput();
        }
    }

    /** Closes a standard input that was held open. */
    public void endInput() {
        try {
            process.getOutputStream().close();
        } catch (IOException closed) {
            // The command ended
        }
    }

    private void readLines(Consumer<String> lines) {
        try (Reader reader =
                new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            eachLine(reader, MAX_LINE, line -> {
                synchronized (delivery) {
                    if (!silent) {
                        lines.accept(line);
                    }
                }
            });
        } catch (IOException closed) {
            // Stopped: what was read was passed on
        } catch (RuntimeException failure) {
            // Not thrown again: nothing would catch it, and its trace would be printed over the screen
            broken = true;
            stop();
        }
    }

    /** Passes on each line of {@code reader}, without the ones over {@code limit} characters. */
    static void eachLine(Reader reader, int limit, Consumer<String> lines) throws IOException {
        StringBuilder line = new StringBuilder();
        boolean tooLong = false;
        int read;
        while ((read = reader.read()) >= 0) {
            if (read == '\n') {
                if (!tooLong) {
                    lines.accept(withoutReturn(line));
                }
                // A new builder after a long line: the old one would keep its size until the end
                line = new StringBuilder();
                tooLong = false;
            } else if (!tooLong) {
                if (line.length() >= limit) {
                    tooLong = true;
                    line = new StringBuilder();
                } else {
                    line.append((char) read);
                }
            }
        }
        if (!line.isEmpty() && !tooLong) {
            lines.accept(withoutReturn(line));
        }
    }

    private static String withoutReturn(StringBuilder line) {
        int length = line.length();
        return line.substring(0, length > 0 && line.charAt(length - 1) == '\r' ? length - 1 : length);
    }

    /** The start of the error output; the rest is read and dropped, so a full pipe never blocks the command. */
    private static String readErrors(InputStream errors) {
        StringBuilder kept = new StringBuilder();
        char[] buffer = new char[1024];
        try (Reader reader = new InputStreamReader(errors, StandardCharsets.UTF_8)) {
            int read;
            while ((read = reader.read(buffer)) >= 0) {
                kept.append(buffer, 0, Math.min(read, MAX_ERRORS - kept.length()));
            }
        } catch (IOException closed) {
            // Stopped: what was read is enough
        }
        return kept.toString();
    }

    /** The commands that still run: for tests. */
    static List<LiveCommand> running() {
        return new ArrayList<>(RUNNING);
    }
}
