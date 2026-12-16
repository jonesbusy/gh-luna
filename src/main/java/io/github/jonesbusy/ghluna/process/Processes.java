package io.github.jonesbusy.ghluna.process;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs a local command (git, gh) with a deadline. The output is read on its own thread, so a command that hangs
 * without closing its output still times out, and a command past its deadline is stopped with its child processes.
 */
public final class Processes {

    /** How long a stopped command has to clean up (lock files, partial clones) before it is killed. */
    static final Duration GRACE = Duration.ofSeconds(3);

    private static final Executor READERS = Executors.newVirtualThreadPerTaskExecutor();

    private Processes() {}

    /** The exit code and the output of a finished command. */
    public record Result(int exitCode, String output) {

        public boolean ok() {
            return exitCode == 0;
        }

        public List<String> lines() {
            return output.lines().toList();
        }
    }

    /** The command did not finish before its deadline, and was stopped. */
    public static final class TimedOut extends IOException {

        TimedOut(String message) {
            super(message);
        }
    }

    /**
     * Runs {@code command} with no input. {@code mergeErrors} puts the error output in the result; otherwise it is
     * dropped.
     *
     * @throws IOException when the command cannot start or fails to finish before {@code timeout}
     */
    public static Result run(
            List<String> command,
            Optional<Path> directory,
            Map<String, String> environment,
            boolean mergeErrors,
            Duration timeout)
            throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command).redirectInput(ProcessBuilder.Redirect.from(nullDevice()));
        directory.ifPresent(dir -> builder.directory(dir.toFile()));
        builder.environment().putAll(environment);
        if (mergeErrors) {
            builder.redirectErrorStream(true);
        } else {
            builder.redirectError(ProcessBuilder.Redirect.DISCARD);
        }
        Process process = builder.start();
        CompletableFuture<String> output = CompletableFuture.supplyAsync(() -> read(process), READERS);
        String name =
                command.isEmpty() ? "command" : Path.of(command.getFirst()).getFileName() + "";
        try {
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                stop(process);
                throw new TimedOut(name + " did not finish in time");
            }
            // The command is done; a child that kept the output open must not hold the answer back
            return new Result(process.exitValue(), output.get(GRACE.toMillis(), TimeUnit.MILLISECONDS));
        } catch (TimeoutException e) {
            stop(process);
            throw new TimedOut(name + " kept its output open after it finished");
        } catch (ExecutionException e) {
            stop(process);
            throw new IOException("Could not read the output of " + name, e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            stop(process);
            throw new IOException(name + " was interrupted", e);
        }
    }

    /**
     * Runs {@code command} with {@code input} on its standard input, and returns its exit code. Its output is dropped,
     * not read: a clipboard tool such as xclip leaves a child behind that keeps the selection, and would hold a pipe open.
     *
     * @throws IOException when the command cannot start or fails to finish before {@code timeout}
     */
    public static int feed(List<String> command, String input, Duration timeout) throws IOException {
        Process process = new ProcessBuilder(command)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
        String name =
                command.isEmpty() ? "command" : Path.of(command.getFirst()).getFileName() + "";
        try {
            try (var in = process.getOutputStream()) {
                in.write(input.getBytes(StandardCharsets.UTF_8));
            }
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                stop(process);
                throw new TimedOut(name + " did not finish in time");
            }
            return process.exitValue();
        } catch (IOException e) {
            stop(process);
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            stop(process);
            throw new IOException(name + " was interrupted", e);
        }
    }

    /** Asks the process and its children to stop, so git can clean up, then kills what is left. */
    static void stop(Process process) {
        List<ProcessHandle> children = process.descendants().toList();
        children.forEach(ProcessHandle::destroy);
        process.destroy();
        try {
            if (!process.waitFor(GRACE.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
        children.stream().filter(ProcessHandle::isAlive).forEach(ProcessHandle::destroyForcibly);
    }

    private static String read(Process process) {
        try {
            return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static File nullDevice() {
        return new File(System.getProperty("os.name", "").startsWith("Windows") ? "NUL" : "/dev/null");
    }
}
