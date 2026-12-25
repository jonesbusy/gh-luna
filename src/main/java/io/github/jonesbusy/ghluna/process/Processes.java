package io.github.jonesbusy.ghluna.process;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs a local command (git, gh) with a deadline. The output is read on its own thread, so a command that hangs
 * without closing its output still times out, and a command past its deadline is stopped with its child processes.
 * Git's repository variables are never passed on, so a command acts on the folder it is given.
 */
public final class Processes {

    /** How long a stopped command has to clean up (lock files, partial clones) before it is killed. */
    static final Duration GRACE = Duration.ofSeconds(3);

    /**
     * Git's variables that pick a repository over the working directory or {@code -C}. Git sets {@code GIT_DIR} for an
     * alias or {@code rebase --exec} run in a worktree, so an inherited one would point every git call at that
     * repository instead of the folder gh-luna names.
     */
    static final Set<String> GIT_REPOSITORY_VARIABLES = Set.of(
            "GIT_DIR",
            "GIT_WORK_TREE",
            "GIT_INDEX_FILE",
            "GIT_COMMON_DIR",
            "GIT_OBJECT_DIRECTORY",
            "GIT_ALTERNATE_OBJECT_DIRECTORIES",
            "GIT_NAMESPACE",
            "GIT_PREFIX");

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
        ProcessBuilder builder = new ProcessBuilder(Executables.resolve(command, environment))
                .redirectInput(ProcessBuilder.Redirect.from(nullDevice()));
        directory.ifPresent(dir -> builder.directory(dir.toFile()));
        environment(builder, environment);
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
     * The first lines of a command's output. {@code cut} says the command printed more and was stopped there, so its
     * exit code is not known.
     */
    public record Head(int exitCode, List<String> lines, boolean cut) {

        public Head {
            lines = List.copyOf(lines);
        }
    }

    /**
     * Runs {@code command} with no input and reads at most {@code limit} lines of its output, its error output dropped.
     * A command that prints more is stopped once the limit is passed, so a search that matches everything never holds
     * its whole output in memory.
     *
     * @throws IOException when the command cannot start or fails to finish before {@code timeout}
     */
    public static Head head(
            List<String> command,
            Optional<Path> directory,
            Map<String, String> environment,
            int limit,
            Duration timeout)
            throws IOException {
        ProcessBuilder builder = new ProcessBuilder(Executables.resolve(command, environment))
                .redirectInput(ProcessBuilder.Redirect.from(nullDevice()))
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        directory.ifPresent(dir -> builder.directory(dir.toFile()));
        environment(builder, environment);
        Process process = builder.start();
        CompletableFuture<List<String>> output =
                CompletableFuture.supplyAsync(() -> readLines(process, limit), READERS);
        String name =
                command.isEmpty() ? "command" : Path.of(command.getFirst()).getFileName() + "";
        try {
            List<String> lines = output.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (lines.size() > limit) {
                stop(process);
                return new Head(-1, lines.subList(0, limit), true);
            }
            if (!process.waitFor(GRACE.toMillis(), TimeUnit.MILLISECONDS)) {
                stop(process);
                throw new TimedOut(name + " closed its output but did not finish");
            }
            return new Head(process.exitValue(), lines, false);
        } catch (TimeoutException e) {
            stop(process);
            throw new TimedOut(name + " did not finish in time");
        } catch (ExecutionException e) {
            stop(process);
            throw new IOException("Could not read the output of " + name, e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            stop(process);
            throw new IOException(name + " was interrupted", e);
        }
    }

    /** Up to {@code limit} + 1 lines: one past the limit says there were more. */
    private static List<String> readLines(Process process, int limit) {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader =
                new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while (lines.size() <= limit && (line = reader.readLine()) != null) {
                lines.add(line);
            }
            return lines;
        } catch (IOException e) {
            // The process was stopped once the limit passed: what was read is the answer
            if (lines.size() > limit) {
                return lines;
            }
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Runs {@code command} with {@code input} on its standard input, and returns its exit code. Its output is dropped,
     * not read: a clipboard tool such as xclip leaves a child behind that keeps the selection, and would hold a pipe open.
     *
     * @throws IOException when the command cannot start or fails to finish before {@code timeout}
     */
    public static int feed(List<String> command, String input, Duration timeout) throws IOException {
        Process process = new ProcessBuilder(Executables.resolve(command, Map.of()))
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

    /** Adds {@code environment}, then drops git's repository variables: the folder alone picks the repository. */
    private static void environment(ProcessBuilder builder, Map<String, String> environment) {
        builder.environment().putAll(environment);
        withoutGitRepository(builder.environment());
    }

    static void withoutGitRepository(Map<String, String> environment) {
        // Windows names are case-insensitive: Git_Dir is GIT_DIR there
        environment.keySet().removeIf(name -> GIT_REPOSITORY_VARIABLES.contains(name.toUpperCase(Locale.ROOT)));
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
