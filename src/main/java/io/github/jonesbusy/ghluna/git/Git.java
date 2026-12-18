package io.github.jonesbusy.ghluna.git;

import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.process.Processes;
import io.github.jonesbusy.ghluna.repo.CloneFiles;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Runs the {@code git} command for the repository screen. Git never prompts: a clone or update that needs a password
 * fails with git's own message instead of hanging the screen.
 */
@Singleton
public class Git {

    static final Duration TIMEOUT = Duration.ofMinutes(2);

    /** A clone, a fetch or a pull reads the network, and a large repository takes a while. */
    static final Duration NETWORK_TIMEOUT = Duration.ofMinutes(15);

    private final String executable;

    /** Set on every git command, over the process's own: tests keep git away from the user's configuration. */
    private final Map<String, String> environment;

    @Inject
    public Git() {
        this("git");
    }

    Git(String executable) {
        this(executable, Map.of());
    }

    Git(String executable, Map<String, String> environment) {
        this.executable = executable;
        this.environment = Map.copyOf(environment);
    }

    /** Lists each untracked file, not its folder, with its path written as {@link #files} writes it. */
    public GitStatus status(Path repository) throws IOException {
        return GitStatus.parse(run(
                repository,
                List.of(
                        "-c",
                        "core.quotePath=false",
                        "status",
                        "--porcelain=v2",
                        "--branch",
                        "--untracked-files=all")));
    }

    /** Without a fetch, {@link #status} counts "behind" against the last fetch only. */
    public void fetch(Path repository) throws IOException {
        run(repository, List.of("fetch", "--quiet"), NETWORK_TIMEOUT);
    }

    /** Updates the checked-out branch from its upstream. Git refuses when that needs a merge commit. */
    public String pull(Path repository) throws IOException {
        return lastLine(run(repository, List.of("pull", "--ff-only"), NETWORK_TIMEOUT), "Pulled.");
    }

    /** Checks out {@code branch}. Git creates a local branch from the remote one when only the remote has it. */
    public String switchTo(Path repository, String branch) throws IOException {
        if (branch.isBlank() || branch.startsWith("-")) {
            throw new IOException("Not a branch name: " + branch);
        }
        return lastLine(run(repository, List.of("switch", "--", branch)), "Switched to " + branch + ".");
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
                // A name git could read as an option is never offered
                .filter(name -> !name.isEmpty() && !name.equals("HEAD") && !name.startsWith("-"))
                .distinct()
                .sorted()
                .toList();
    }

    /**
     * Whether git can still read {@code remote}, with the user's own git credentials. Any failure counts as not
     * reachable: a caller that deletes on "not reachable" must have its own proof that the remote is gone.
     */
    public boolean reachable(Path repository, String remote) {
        if (remote.isBlank() || remote.startsWith("-")) {
            return false;
        }
        try {
            run(repository, List.of("ls-remote", "--quiet", remote, "HEAD"), NETWORK_TIMEOUT);
            return true;
        } catch (IOException unreachable) {
            return false;
        }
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

    /**
     * Creates {@code branch} from the checked-out commit and switches to it. Changes not committed come along. Git
     * refuses a name it would not take, or one a branch already has.
     */
    public String createBranch(Path repository, String branch) throws IOException {
        if (branch.isBlank() || branch.startsWith("-")) {
            throw new IOException("Not a branch name: " + branch);
        }
        run(repository, List.of("check-ref-format", "--branch", branch));
        run(repository, List.of("switch", "--quiet", "--create", branch));
        return "Created " + branch + " and switched to it.";
    }

    /**
     * Commits {@code paths}, as they are in the working tree, with {@code message}: new, changed and deleted files
     * alike, and a renamed file with the path it had. Other changes stay out, staged or not. With no path, every change
     * is committed. Git's own hooks run. Returns the new commit's short id.
     */
    public String commit(Path repository, String message, List<String> paths) throws IOException {
        if (message.isBlank()) {
            throw new IOException("A commit needs a message");
        }
        List<String> commit = new ArrayList<>(List.of("commit", "--quiet", "--cleanup=whitespace", "-m", message));
        if (paths.isEmpty()) {
            run(repository, List.of("add", "--all"));
        } else {
            Map<String, String> origins = status(repository).origins();
            List<String> pathspecs = new ArrayList<>();
            for (String path : paths) {
                pathspecs.add(path);
                Optional.ofNullable(origins.get(path)).ifPresent(pathspecs::add);
            }
            // The path a renamed file had is gone from the working tree: git add would refuse it, the commit takes it
            List<String> add = new ArrayList<>(List.of("--literal-pathspecs", "add", "--all", "--"));
            add.addAll(paths);
            run(repository, add);
            commit.addAll(0, List.of("--literal-pathspecs"));
            commit.addAll(List.of("--only", "--"));
            commit.addAll(pathspecs);
        }
        run(repository, commit);
        return lastLine(run(repository, List.of("rev-parse", "--short", "HEAD")), "");
    }

    /**
     * Pushes the checked-out branch: to its upstream when it has one, otherwise to a branch of the same name on {@code
     * remote}, which becomes its upstream.
     */
    public String push(Path repository, String remote) throws IOException {
        if (hasUpstream(repository)) {
            run(repository, List.of("push", "--quiet"), NETWORK_TIMEOUT);
            return "Pushed.";
        }
        if (remote.isBlank() || remote.startsWith("-")) {
            throw new IOException("Not a remote: " + remote);
        }
        run(repository, List.of("push", "--quiet", "--set-upstream", remote, "HEAD"), NETWORK_TIMEOUT);
        return "Pushed to " + remote + ", which the branch now tracks.";
    }

    /** The message of the checked-out commit, empty in a repository without a commit. */
    public Optional<String> lastMessage(Path repository) {
        try {
            String message = String.join("\n", run(repository, List.of("log", "-1", "--format=%B")))
                    .strip();
            return message.isEmpty() ? Optional.empty() : Optional.of(message);
        } catch (IOException noCommit) {
            return Optional.empty();
        }
    }

    /**
     * What the working tree changes against the last commit, staged or not, then each untracked file as a new one. Read
     * only: nothing is staged. An untracked file too large or not text has no patch.
     */
    public List<FileDiff> diff(Path repository) throws IOException {
        List<FileDiff> files = new ArrayList<>(LocalDiff.parse(run(
                repository,
                List.of(
                        "-c",
                        "core.quotePath=false",
                        "diff",
                        "HEAD",
                        "--no-color",
                        "--no-ext-diff",
                        "--no-textconv",
                        "--find-renames"))));
        List<String> untracked = run(
                        repository, List.of("-c", "core.quotePath=false", "ls-files", "--others", "--exclude-standard"))
                .stream()
                .filter(line -> !line.isBlank())
                .sorted()
                .toList();
        for (String path : untracked) {
            files.add(LocalDiff.untracked(path, readable(repository, path)));
        }
        return files;
    }

    private static Optional<String> readable(Path repository, String path) {
        try {
            return Optional.of(CloneFiles.read(repository, path));
        } catch (IOException notText) {
            return Optional.empty();
        }
    }

    /** The destination must not exist yet. */
    public void clone(String url, Path destination) throws IOException {
        Path parent = destination.toAbsolutePath().getParent();
        run(
                parent,
                List.of(
                        "clone",
                        "--quiet",
                        "--",
                        url,
                        destination.toAbsolutePath().toString()),
                NETWORK_TIMEOUT);
    }

    private List<String> run(Path directory, List<String> arguments) throws IOException {
        return run(directory, arguments, TIMEOUT);
    }

    /**
     * Runs git in {@code directory}. Git never prompts and never takes an optional lock, so a commit in another terminal
     * does not meet a lock this screen holds.
     */
    private List<String> run(Path directory, List<String> arguments, Duration timeout) throws IOException {
        List<String> command = new ArrayList<>(arguments.size() + 1);
        command.add(executable);
        command.addAll(arguments);
        Map<String, String> environment = new HashMap<>(this.environment);
        environment.put("GIT_TERMINAL_PROMPT", "0");
        environment.put("GIT_OPTIONAL_LOCKS", "0");
        if (timeout.equals(NETWORK_TIMEOUT) && sshUnconfigured(directory)) {
            environment.put("GIT_SSH_COMMAND", "ssh -o BatchMode=yes");
        }
        String name = arguments.stream()
                .filter(argument -> !argument.startsWith("-") && !argument.contains("="))
                .findFirst()
                .orElse("");
        Processes.Result result;
        try {
            result = Processes.run(command, Optional.of(directory), environment, true, timeout);
        } catch (Processes.TimedOut late) {
            throw new IOException("git " + name + " did not finish in time", late);
        }
        List<String> lines = result.lines();
        if (!result.ok()) {
            throw new IOException(lastLine(lines, "git " + name + " failed"));
        }
        return lines;
    }

    /**
     * Whether ssh is left to git's default, so batch mode can be asked for. A user's own ssh command (a key, an agent
     * wrapper) is kept as it is: git ranks the environment above {@code core.sshCommand}.
     */
    private boolean sshUnconfigured(Path directory) {
        if (System.getenv("GIT_SSH_COMMAND") != null || System.getenv("GIT_SSH") != null) {
            return false;
        }
        try {
            Processes.Result configured = Processes.run(
                    List.of(executable, "config", "--get", "core.sshCommand"),
                    Optional.of(directory),
                    environment,
                    false,
                    TIMEOUT);
            return !configured.ok() || configured.output().isBlank();
        } catch (IOException e) {
            return true;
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
