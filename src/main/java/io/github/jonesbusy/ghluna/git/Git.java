package io.github.jonesbusy.ghluna.git;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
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

    /**
     * Makes the checked-out branch match its upstream: changes to tracked files and commits not pushed are dropped.
     * Untracked files stay: when the upstream tracks a path that is an untracked or ignored file here, the reset is
     * refused before it starts, since git would overwrite that file without asking. Git refuses when the branch has no
     * upstream.
     */
    public String reset(Path repository) throws IOException {
        List<String> inTheWay = resetWouldOverwrite(repository);
        if (!inTheWay.isEmpty()) {
            int shown = Math.min(3, inTheWay.size());
            String names = String.join(", ", inTheWay.subList(0, shown))
                    + (inTheWay.size() > shown ? " and " + (inTheWay.size() - shown) + " more" : "");
            throw new IOException("The upstream tracks untracked files here, which the reset would overwrite: " + names
                    + ". Move or remove them first");
        }
        return lastLine(run(repository, List.of("reset", "--hard", "@{upstream}")), "Reset to the upstream.");
    }

    /**
     * The untracked or ignored files a reset to the upstream would overwrite: paths the upstream adds that exist here
     * without being tracked, or that sit under a path that is such a file.
     */
    List<String> resetWouldOverwrite(Path repository) throws IOException {
        List<String> added = run(
                        repository,
                        List.of(
                                "-c",
                                "core.quotePath=false",
                                "diff",
                                "--name-only",
                                "--no-renames",
                                "--diff-filter=A",
                                "HEAD",
                                "@{upstream}"))
                .stream()
                .filter(line -> !line.isBlank())
                .toList();
        List<String> present = new ArrayList<>();
        for (String path : added) {
            blocking(repository, path).ifPresent(found -> {
                if (!present.contains(found)) {
                    present.add(found);
                }
            });
        }
        if (present.isEmpty()) {
            return List.of();
        }
        List<String> arguments = new ArrayList<>(List.of("-c", "core.quotePath=false", "ls-files", "--"));
        arguments.addAll(present);
        List<String> tracked = run(repository, arguments);
        return present.stream().filter(path -> !tracked.contains(path)).toList();
    }

    /** The path on disk that stands where the upstream adds {@code path}: the path itself, or a file in its place. */
    private static Optional<String> blocking(Path repository, String path) {
        if (Files.exists(repository.resolve(path), LinkOption.NOFOLLOW_LINKS)) {
            return Optional.of(path);
        }
        int slash = path.indexOf('/');
        while (slash > 0) {
            String parent = path.substring(0, slash);
            if (Files.isRegularFile(repository.resolve(parent), LinkOption.NOFOLLOW_LINKS)) {
                return Optional.of(parent);
            }
            slash = path.indexOf('/', slash + 1);
        }
        return Optional.empty();
    }

    /**
     * The branches to switch to, local and remote, by name: a remote branch reads without its remote, and one that is
     * also local is listed once. Sorted by name.
     */
    public List<String> branches(Path repository) throws IOException {
        return branchNames(
                run(repository, List.of("for-each-ref", "--format=%(refname)", "refs/heads", "refs/remotes")));
    }

    static List<String> branchNames(List<String> refs) {
        return refs.stream()
                .map(String::strip)
                .map(ref -> {
                    if (ref.startsWith("refs/heads/")) {
                        return ref.substring("refs/heads/".length());
                    }
                    String remote = ref.startsWith("refs/remotes/") ? ref.substring("refs/remotes/".length()) : "";
                    int slash = remote.indexOf('/');
                    return slash < 0 ? "" : remote.substring(slash + 1);
                })
                .filter(name -> !name.isEmpty() && !name.equals("HEAD"))
                .distinct()
                .sorted()
                .toList();
    }

    /** Whether the checked-out branch tracks an upstream, so a pull has somewhere to read from. */
    public boolean hasUpstream(Path repository) {
        try {
            run(repository, List.of("rev-parse", "--abbrev-ref", "--symbolic-full-name", "@{upstream}"));
            return true;
        } catch (IOException noUpstream) {
            return false;
        }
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
