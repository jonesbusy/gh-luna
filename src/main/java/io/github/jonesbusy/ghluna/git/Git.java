package io.github.jonesbusy.ghluna.git;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs the {@code git} command for the repository screen. Git never prompts: a clone or pull that needs a password
 * fails with git's own message instead of hanging the screen.
 */
@Singleton
public class Git {

    /** Longest a single git command may run before it is stopped. */
    static final Duration TIMEOUT = Duration.ofMinutes(2);

    private static final Executor READERS = Executors.newVirtualThreadPerTaskExecutor();

    private final String executable;

    @Inject
    public Git() {
        this("git");
    }

    Git(String executable) {
        this.executable = executable;
    }

    /** The state of the clone at {@code repository}. */
    public GitStatus status(Path repository) throws IOException {
        return GitStatus.parse(run(repository, List.of("status", "--porcelain=v2", "--branch")));
    }

    /**
     * Fetches the remotes, so {@link #status} counts commits against what is on GitHub now. Without it, "behind"
     * only reflects the last fetch.
     */
    public void fetch(Path repository) throws IOException {
        run(repository, List.of("fetch", "--quiet"));
    }

    /** Fast-forwards the checked-out branch from its upstream. Refuses anything that is not a fast-forward. */
    public String pull(Path repository) throws IOException {
        return lastLine(run(repository, List.of("pull", "--ff-only")), "Pulled.");
    }

    /** Clones {@code url} into {@code destination}, which must not exist yet. */
    public void clone(String url, Path destination) throws IOException {
        Path parent = destination.toAbsolutePath().getParent();
        run(
                parent,
                List.of("clone", "--quiet", url, destination.toAbsolutePath().toString()));
    }

    private List<String> run(Path directory, List<String> arguments) throws IOException {
        List<String> command = new ArrayList<>(arguments.size() + 1);
        command.add(executable);
        command.addAll(arguments);
        ProcessBuilder builder =
                new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true);
        Map<String, String> environment = builder.environment();
        environment.put("GIT_TERMINAL_PROMPT", "0");
        environment.putIfAbsent("GIT_SSH_COMMAND", "ssh -o BatchMode=yes");
        Process process = builder.start();
        process.getOutputStream().close();
        try {
            String output = CompletableFuture.supplyAsync(() -> read(process), READERS)
                    .get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            if (!process.waitFor(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("git " + arguments.get(0) + " did not finish in time");
            }
            List<String> lines = output.lines().toList();
            if (process.exitValue() != 0) {
                throw new IOException(lastLine(lines, "git " + arguments.get(0) + " failed"));
            }
            return lines;
        } catch (TimeoutException e) {
            process.destroyForcibly();
            throw new IOException("git " + arguments.get(0) + " did not finish in time", e);
        } catch (ExecutionException e) {
            throw new IOException("Could not read git output", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IOException("git " + arguments.get(0) + " was interrupted", e);
        }
    }

    private static String read(Process process) {
        try {
            return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The last non-blank line: git puts the reason of a failure there. */
    static String lastLine(List<String> lines, String fallback) {
        for (int index = lines.size() - 1; index >= 0; index--) {
            if (!lines.get(index).isBlank()) {
                return lines.get(index).strip();
            }
        }
        return fallback;
    }
}
