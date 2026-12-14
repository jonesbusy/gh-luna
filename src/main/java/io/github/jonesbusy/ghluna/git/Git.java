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
 * Runs the {@code git} command for the repository screen. Git never prompts: a clone or update that needs a password
 * fails with git's own message instead of hanging the screen.
 */
@Singleton
public class Git {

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

    public GitStatus status(Path repository) throws IOException {
        return GitStatus.parse(run(repository, List.of("status", "--porcelain=v2", "--branch")));
    }

    /** Without a fetch, {@link #status} counts "behind" against the last fetch only. */
    public void fetch(Path repository) throws IOException {
        run(repository, List.of("fetch", "--quiet"));
    }

    /** Updates the checked-out branch from its upstream. Git refuses when that needs a merge commit. */
    public String pull(Path repository) throws IOException {
        return lastLine(run(repository, List.of("pull", "--ff-only")), "Pulled.");
    }

    /** Checks out {@code branch}. Git creates a local branch from the remote one when only the remote has it. */
    public String switchTo(Path repository, String branch) throws IOException {
        return lastLine(run(repository, List.of("switch", branch)), "Switched to " + branch + ".");
    }

    /** The files of the working tree, tracked or not, without the ignored ones: paths relative to the clone. */
    public List<String> files(Path repository) throws IOException {
        return run(
                        repository,
                        List.of("-c", "core.quotePath=false", "ls-files", "--cached", "--others", "--exclude-standard"))
                .stream()
                .filter(line -> !line.isBlank())
                .distinct()
                .toList();
    }

    /** The destination must not exist yet. */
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
        String name = arguments.stream()
                .filter(argument -> !argument.startsWith("-") && !argument.contains("="))
                .findFirst()
                .orElse("");
        try {
            String output = CompletableFuture.supplyAsync(() -> read(process), READERS)
                    .get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            if (!process.waitFor(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("git " + name + " did not finish in time");
            }
            List<String> lines = output.lines().toList();
            if (process.exitValue() != 0) {
                throw new IOException(lastLine(lines, "git " + name + " failed"));
            }
            return lines;
        } catch (TimeoutException e) {
            process.destroyForcibly();
            throw new IOException("git " + name + " did not finish in time", e);
        } catch (ExecutionException e) {
            throw new IOException("Could not read git output", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IOException("git " + name + " was interrupted", e);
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
