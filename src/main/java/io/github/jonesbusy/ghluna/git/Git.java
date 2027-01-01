package io.github.jonesbusy.ghluna.git;

import io.github.jonesbusy.ghluna.github.Blame;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.Signature;
import io.github.jonesbusy.ghluna.github.Tag;
import io.github.jonesbusy.ghluna.process.Processes;
import io.github.jonesbusy.ghluna.repo.CloneFiles;
import io.github.jonesbusy.ghluna.repo.RepoStats;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Runs the {@code git} command for the repository screen. Git never prompts: a clone or update that needs a password
 * fails with git's own message instead of hanging the screen.
 */
@Singleton
public class Git {

    static final Duration TIMEOUT = Duration.ofMinutes(2);

    /** A clone, a fetch or a pull reads the network, and a large repository takes a while. */
    static final Duration NETWORK_TIMEOUT = Duration.ofMinutes(15);

    /** A commit runs the user's hooks, a checkout their filters (Git LFS downloads): both may take a while too. */
    static final Duration HOOKS_TIMEOUT = Duration.ofMinutes(15).plusSeconds(1);

    /** Remote branches a bulk deletion pushes away at once at most. */
    static final int PARALLEL_PUSHES = 8;

    /** Worktrees a bulk removal checks and removes at once at most: the disk work of more than 4 was slower. */
    static final int PARALLEL_REMOVALS = 4;

    /** How long a push waits for the packed refs lock another push holds. */
    private static final Duration PACKED_REFS_TIMEOUT = Duration.ofSeconds(30);

    private final String executable;

    /** Set on every git command, over the process's own: tests keep git away from the user's configuration. */
    private final Map<String, String> environment;

    /** The folders the user trusts although their own configuration names a program or another work tree. */
    private final TrustedFolders trusted;

    /** The history last counted in each folder, by its head: counting walks every commit. */
    private final Map<Path, Counted> counted = new ConcurrentHashMap<>();

    private record Counted(String head, RepoStats.History history) {}

    /** What each folder's own configuration holds, read once per run and again by {@link #untrusted}. */
    private final Map<Path, Inspection> inspected = new ConcurrentHashMap<>();

    /** The risky settings and hooks of a folder, by name, and the fingerprint of their values and contents. */
    private record Inspection(List<String> settings, String fingerprint) {}

    @Inject
    public Git() {
        this("git", Map.of(), TrustedFolders.user());
    }

    Git(String executable) {
        this(executable, Map.of());
    }

    Git(String executable, Map<String, String> environment) {
        this(executable, environment, TrustedFolders.none());
    }

    Git(String executable, Map<String, String> environment, TrustedFolders trusted) {
        this.executable = executable;
        this.environment = Map.copyOf(environment);
        this.trusted = trusted;
    }

    /**
     * What the repository's own configuration or hooks set that makes git run a program or work on another folder,
     * read afresh; empty for a plain clone, or for a folder the user trusted while it held the same settings, values
     * and hooks. It only reads the configuration: until the folder is trusted, every other git command here is refused
     * with {@link UntrustedFolderException}.
     */
    public List<String> untrusted(Path repository) throws IOException {
        Path folder = realFolder(repository);
        Inspection found = inspect(folder);
        inspected.put(folder, found);
        return allowed(folder, found) ? List.of() : found.settings();
    }

    /**
     * Runs git in the folder from now on, in this run and the next ones, as long as its configuration and hooks stay
     * as {@link #untrusted} last read them: what the user was shown.
     */
    public void trust(Path repository) throws IOException {
        Path folder = realFolder(repository);
        Inspection seen = inspected.get(folder);
        if (seen == null) {
            seen = inspect(folder);
            inspected.put(folder, seen);
        }
        if (!seen.settings().isEmpty()) {
            trusted.add(folder, seen.fingerprint());
        }
    }

    /**
     * Trusts {@code worktree} as the user trusted {@code source}, the clone it was made from: both share one
     * configuration and its hooks. One that differs, by a setting of its own, stays untrusted.
     */
    public void inheritTrust(Path source, Path worktree) throws IOException {
        Path from = realFolder(source);
        Path folder = realFolder(worktree);
        Inspection there = inspect(from);
        Inspection here = inspect(folder);
        if (!allowed(folder, here) && allowed(from, there) && here.fingerprint().equals(there.fingerprint())) {
            inspected.put(folder, here);
            trusted.add(folder, here.fingerprint());
        }
    }

    private boolean allowed(Path folder, Inspection found) {
        return found.settings().isEmpty() || trusted.contains(folder, found.fingerprint());
    }

    /** Refuses to run git where the repository's own configuration could run a program the user never chose. */
    private void guard(Path directory) throws IOException {
        Path folder = realFolder(directory);
        Inspection found = inspected.get(folder);
        if (found == null) {
            found = inspect(folder);
            inspected.put(folder, found);
        }
        if (!allowed(folder, found)) {
            throw new UntrustedFolderException(folder, found.settings());
        }
    }

    private static Path realFolder(Path directory) {
        try {
            return directory.toRealPath();
        } catch (IOException missing) {
            return directory.toAbsolutePath().normalize();
        }
    }

    /**
     * Reads the repository's own configuration, never the user's or the system's, and its hooks. These commands run no
     * program the configuration names: {@code config} and {@code rev-parse} start no fsmonitor, filter or ssh.
     */
    private Inspection inspect(Path folder) throws IOException {
        List<LocalConfig.Entry> entries =
                new ArrayList<>(LocalConfig.entries(read(folder, "config", "--local", "--includes", "--list", "-z")));
        if (LocalConfig.perWorktree(names(entries))) {
            entries.addAll(LocalConfig.entries(read(folder, "config", "--worktree", "--includes", "--list", "-z")));
        }
        List<LocalConfig.Entry> risky = new ArrayList<>(entries.stream()
                .filter(entry -> LocalConfig.risky(entry.name()))
                .toList());
        List<String> places = read(folder, "rev-parse", "--show-toplevel", "--git-common-dir")
                .lines()
                .filter(line -> !line.isBlank())
                .toList();
        if (places.size() < 2) {
            throw new IOException("Not a git work tree: " + folder);
        }
        // A submodule names its own folder as its work tree: only another folder is a risk
        if (LocalConfig.movesWorkTree(names(risky))
                && realFolder(Path.of(places.get(0))).equals(folder)) {
            risky.removeIf(entry -> entry.name().equalsIgnoreCase("core.worktree"));
        }
        Map<String, String> hooks = names(risky).stream().anyMatch(name -> name.equalsIgnoreCase("core.hookspath"))
                ? Map.of()
                : hooks(folder.resolve(places.get(1)).resolve("hooks"));
        List<String> found = new ArrayList<>(LocalConfig.risky(names(risky)));
        hooks.keySet().stream().sorted().map(hook -> "hook " + hook).forEach(found::add);
        return new Inspection(List.copyOf(found), LocalConfig.fingerprint(risky, hooks));
    }

    private static List<String> names(List<LocalConfig.Entry> entries) {
        return entries.stream().map(LocalConfig.Entry::name).toList();
    }

    /**
     * The hooks git would run, each with a digest of its content: a file in the hooks folder, not one of the samples
     * git puts there.
     */
    private static Map<String, String> hooks(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return Map.of();
        }
        boolean windows =
                System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        List<Path> found;
        try (var entries = Files.list(folder)) {
            found = entries.filter(Files::isRegularFile)
                    .filter(hook -> !hook.getFileName().toString().endsWith(".sample"))
                    // Git for Windows runs a hook whatever its permissions
                    .filter(hook -> windows || Files.isExecutable(hook))
                    .toList();
        }
        Map<String, String> hooks = new HashMap<>();
        for (Path hook : found) {
            hooks.put(hook.getFileName().toString(), digest(hook));
        }
        return hooks;
    }

    private static String digest(Path file) {
        try {
            return HexFormat.of().formatHex(LocalConfig.sha256().digest(Files.readAllBytes(file)));
        } catch (IOException unreadable) {
            // Git cannot run a hook it cannot read either: it still counts, as a hook whose content is unknown
            return "unreadable";
        }
    }

    /** Output of a git command that only reads, run without {@link #guard}. */
    private String read(Path folder, String... arguments) throws IOException {
        List<String> command = new ArrayList<>(arguments.length + 1);
        command.add(executable);
        command.addAll(List.of(arguments));
        Map<String, String> environment = quiet();
        Processes.Result result;
        try {
            result = Processes.run(command, Optional.of(folder), environment, false, TIMEOUT);
        } catch (Processes.TimedOut late) {
            throw new IOException("git " + arguments[0] + " did not finish in time", late);
        }
        if (!result.ok()) {
            throw new IOException("Could not read the git config of " + folder);
        }
        return result.output();
    }

    /** Lists each untracked file, not its folder, with its path written as {@link #files} writes it. */
    public GitStatus status(Path repository) throws IOException {
        GitStatus status = GitStatus.parseRecords(records(
                repository,
                List.of(
                        "status",
                        "--porcelain=v2",
                        "--branch",
                        "--untracked-files=all",
                        // A submodule's new commits show; its own changes would need git run inside it
                        "--ignore-submodules=dirty",
                        "-z")));
        return status.upstream().isPresent() ? status : status.withPull(pullOf(repository, status.branch()));
    }

    /**
     * Without a fetch, {@link #status} counts "behind" against the last fetch only. The remote branches deleted since
     * the last fetch are pruned, so a local branch that tracked one reads as gone.
     */
    public void fetch(Path repository) throws IOException {
        List<String> arguments = new ArrayList<>(List.of("fetch", "--quiet", "--prune", "--no-recurse-submodules"));
        if (!fetchesByDefault(repository)) {
            arguments.add("--all");
        }
        run(repository, arguments, NETWORK_TIMEOUT);
    }

    /**
     * Whether a fetch without a remote finds one: the remote of the checked-out branch, else the only remote, else
     * {@code origin}. Git fails when that remote is not there.
     */
    private boolean fetchesByDefault(Path repository) throws IOException {
        List<String> remotes = remotes(repository).stream().map(GitRemote::name).toList();
        String tracked = checkedOut(repository)
                .map(branch -> config(repository, "branch." + branch + ".remote"))
                .orElse("");
        return remotes.isEmpty()
                || (tracked.isEmpty()
                        ? remotes.size() == 1 || remotes.contains("origin")
                        : remotes.contains(tracked) || !GitRemote.validName(tracked));
    }

    /**
     * The local branches whose configuration names no remote branch to pull from: none was ever set, or its remote is
     * gone. One that follows an address or another local branch was set that way, and is left out.
     */
    public Set<String> untracking(Path repository) throws IOException {
        Set<String> remotes = remotes(repository).stream().map(GitRemote::name).collect(Collectors.toSet());
        Map<String, String> settings = new HashMap<>();
        List<String> lines;
        try {
            lines = run(repository, List.of("config", "--get-regexp", "^branch\\..*\\.(remote|merge)$"));
        } catch (IOException none) {
            // git config exits 1 when nothing matches: no branch tracks anything
            lines = List.of();
        }
        for (String line : lines) {
            int space = line.indexOf(' ');
            if (space > 0) {
                settings.put(line.substring(0, space), line.substring(space + 1).strip());
            }
        }
        Set<String> found = new HashSet<>();
        for (String ref : run(repository, List.of("for-each-ref", "--format=%(refname)", "refs/heads"))) {
            String branch = ref.substring("refs/heads/".length());
            String remote = settings.getOrDefault("branch." + branch + ".remote", "");
            boolean named = remotes.contains(remote) || !remote.isEmpty() && !GitRemote.validName(remote);
            if (!named
                    || settings.getOrDefault("branch." + branch + ".merge", "").isEmpty()) {
                found.add(branch);
            }
        }
        return found;
    }

    /** Makes the local {@code branch} pull from the branch of the same name on {@code remote}. Moves no commit. */
    public String track(Path repository, String remote, String branch) throws IOException {
        requireRemote(remote);
        requireBranch(branch);
        String local = "refs/heads/" + branch;
        String tracked = "refs/remotes/" + remote + "/" + branch;
        if (commit(repository, local).isEmpty()) {
            throw new IOException("No local branch " + branch);
        }
        try {
            run(
                    repository,
                    List.of("fetch", "--quiet", "--no-recurse-submodules", remote, "+" + local + ":" + tracked),
                    NETWORK_TIMEOUT);
        } catch (IOException unreachable) {
            // Offline, the branch as last fetched is enough to follow it
            if (commit(repository, tracked).isEmpty()) {
                throw unreachable;
            }
        }
        run(repository, List.of("branch", "--quiet", "--set-upstream-to=" + tracked, "--", branch));
        return branch + " now pulls from " + remote + "/" + branch + ".";
    }

    // Stashes, remotes and worktrees

    /** The stashes of the clone, the newest first. */
    public List<GitStash> stashes(Path repository) throws IOException {
        return GitStash.parse(run(repository, List.of("stash", "list", "--format=%gd%x09%ct%x09%gs")));
    }

    /** What a stash holds against the commit it was made on, its untracked files included. */
    public List<FileDiff> stashDiff(Path repository, GitStash stash) throws IOException {
        List<String> arguments = new ArrayList<>(List.of(
                "-c",
                "core.quotePath=false",
                "stash",
                "show",
                "--patch",
                "--no-color",
                "--no-ext-diff",
                "--no-textconv",
                "--find-renames"));
        arguments.addAll(LocalDiff.PREFIXES);
        // Older git has no --include-untracked for show: the tracked changes are still worth showing
        try {
            List<String> withUntracked = new ArrayList<>(arguments);
            withUntracked.add("--include-untracked");
            withUntracked.add(stash.ref());
            return LocalDiff.parse(run(repository, withUntracked));
        } catch (IOException older) {
            arguments.add(stash.ref());
            return LocalDiff.parse(run(repository, arguments));
        }
    }

    /** The remotes of the clone, with their fetch and push addresses and whether gh-luna blocked them. */
    public List<GitRemote> remotes(Path repository) throws IOException {
        List<String> lines;
        try {
            lines = run(repository, List.of("config", "--get-regexp", "^remote\\."));
        } catch (IOException none) {
            // git config exits 1 when nothing matches: a clone without a remote
            return List.of();
        }
        return GitRemote.parse(lines);
    }

    /** The worktrees of the clone, the main one first. */
    public List<GitWorktree> worktrees(Path repository) throws IOException {
        return GitWorktree.parse(run(repository, List.of("worktree", "list", "--porcelain")));
    }

    /** Resolve once so a moving ref cannot change the checkout during worktree add. */
    public void addTask(Path source, Path folder, String branch, String base) throws IOException {
        if (Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Folder already exists: " + folder);
        String commit =
                lastLine(run(source, List.of("rev-parse", "--verify", "--end-of-options", base + "^{commit}")), "");
        if (!commit.matches("[0-9a-f]{40}|[0-9a-f]{64}")) throw new IOException("Cannot resolve " + base);
        run(
                source,
                List.of("worktree", "add", "--quiet", "-b", branch, "--", folder.toString(), commit),
                HOOKS_TIMEOUT);
    }

    public void verifyTask(Path source, Path folder, Optional<String> expected) throws IOException {
        Optional<String> current = worktrees(source).stream()
                .filter(tree -> !tree.main()
                        && tree.path().equals(folder)
                        && tree.prunable().isEmpty())
                .findFirst()
                .flatMap(GitWorktree::branch);
        if (!folder.toRealPath().equals(folder)
                || !source.toRealPath().equals(source)
                || current.isEmpty()
                || expected.isPresent() && !expected.equals(current)
                || !run(folder, List.of("symbolic-ref", "HEAD")).equals(List.of("refs/heads/" + current.get()))
                || !run(folder, List.of("rev-parse", "--path-format=absolute", "--git-common-dir"))
                        .equals(run(source, List.of("rev-parse", "--path-format=absolute", "--git-common-dir"))))
            throw new IOException("Expected " + expected.orElse("a local branch") + ", found "
                    + current.orElse("no registered branch") + ". Check the task in Herdr. Cannot verify worktree in "
                    + folder);
    }

    /** Fails unless {@code folder} is a linked worktree of {@code source} that can go without losing a commit. */
    public void verifyRemovable(Path source, Path folder) throws IOException {
        GitWorktree tree = worktrees(source).stream()
                .filter(each -> !each.main() && each.path().equals(folder))
                .findFirst()
                .orElseThrow(() -> new IOException(folder + " is not a worktree of " + source));
        if (tree.locked().isPresent()) {
            throw new IOException(folder + " is locked: unlock it with git worktree unlock first");
        }
        if (tree.branch().isEmpty()) {
            throw new IOException(folder + " is on no branch, so its commits could be lost: switch it to one first");
        }
    }

    /** The files of {@code folder} that are changed or untracked, whatever the user's settings hide. */
    public List<String> uncommitted(Path folder) throws IOException {
        List<String> files = new ArrayList<>();
        for (String entry : records(
                folder,
                List.of(
                        "status",
                        "--porcelain",
                        "--untracked-files=normal",
                        "--ignore-submodules=none",
                        "--no-renames",
                        "-z"))) {
            if (entry.length() > 3) {
                files.add(entry.substring(3));
            }
        }
        return List.copyOf(files);
    }

    /** Removes the worktree of a task. Without {@code discard}, git refuses one with uncommitted work. */
    public void removeTask(Path source, Path folder, boolean discard) throws IOException {
        List<String> remove = new ArrayList<>(List.of("worktree", "remove"));
        if (discard) {
            remove.add("--force");
        }
        remove.addAll(List.of("--", folder.toString()));
        run(source, remove);
    }

    /** Runs a change the user confirmed, and says what it did. */
    public String change(Path repository, CloneChange change) throws IOException {
        return change(repository, change, (done, total) -> {});
    }

    /**
     * Runs a change the user confirmed, and says what it did. {@code progress} hears how many of a bulk removal are done,
     * from any thread.
     */
    public String change(Path repository, CloneChange change, BiConsumer<Integer, Integer> progress)
            throws IOException {
        return change(repository, change, progress, _ -> Optional.empty());
    }

    /** The same, asking {@code check} about each worktree just before it is removed. */
    public String change(
            Path repository, CloneChange change, BiConsumer<Integer, Integer> progress, Kept.Check<GitWorktree> check)
            throws IOException {
        return switch (change) {
            case CloneChange.Stash stash -> stash(repository, stash);
            case CloneChange.ApplyStash apply -> applyStash(repository, apply);
            case CloneChange.DropStash drop -> {
                requireListed(repository, drop.stash());
                run(repository, List.of("stash", "drop", "--quiet", drop.stash().ref()));
                yield "Dropped " + drop.stash().ref() + ".";
            }
            case CloneChange.AddRemote add -> addRemote(repository, add);
            case CloneChange.RemoveRemote remove -> {
                if (!GitRemote.validName(remove.name())) {
                    throw new IOException("Not a remote name: " + remove.name());
                }
                run(repository, List.of("remote", "remove", remove.name()));
                yield "Removed the remote " + remove.name() + ".";
            }
            case CloneChange.RenameRemote rename -> renameRemote(repository, rename);
            case CloneChange.BlockRemote block -> blockRemote(repository, block);
            case CloneChange.AddWorktree add -> addWorktree(repository, add);
            case CloneChange.RemoveWorktrees remove -> removeWorktrees(repository, remove, progress, check);
            case CloneChange.PruneWorktrees _ -> {
                run(repository, List.of("worktree", "prune"));
                yield "Pruned the worktrees whose folders are gone.";
            }
        };
    }

    private String stash(Path repository, CloneChange.Stash stash) throws IOException {
        List<String> arguments = new ArrayList<>(List.of("stash", "push", "--quiet"));
        if (stash.untracked()) {
            arguments.add("--include-untracked");
        }
        if (!stash.message().isBlank()) {
            arguments.addAll(List.of("--message", stash.message().strip()));
        }
        int before = stashes(repository).size();
        run(repository, arguments);
        return stashes(repository).size() > before ? "Stashed the changes as stash@{0}." : "No local changes to stash.";
    }

    /** A stash is named by its place, which another one takes when the stashes change: the one meant must still be there. */
    private void requireListed(Path repository, GitStash stash) throws IOException {
        if (!stashes(repository).contains(stash)) {
            throw new IOException("The stashes changed since they were listed: " + stash.ref() + " was left alone");
        }
    }

    /** Git keeps a stash whose apply conflicts, even on a pop: the user then fixes the files and drops it. */
    private String applyStash(Path repository, CloneChange.ApplyStash apply) throws IOException {
        requireListed(repository, apply.stash());
        String ref = apply.stash().ref();
        try {
            run(repository, List.of("stash", apply.pop() ? "pop" : "apply", "--quiet", ref));
        } catch (IOException failure) {
            long conflicts = run(repository, List.of("diff", "--name-only", "--diff-filter=U")).stream()
                    .filter(line -> !line.isBlank())
                    .count();
            if (conflicts > 0) {
                throw new IOException(
                        "conflicts in " + conflicts + (conflicts == 1 ? " file" : " files")
                                + ", the stash was kept: fix them, then commit, or drop the stash",
                        failure);
            }
            throw failure;
        }
        return apply.pop() ? "Applied and dropped " + ref + "." : "Applied " + ref + "; the stash is kept.";
    }

    private String addRemote(Path repository, CloneChange.AddRemote add) throws IOException {
        if (!GitRemote.validName(add.name())) {
            throw new IOException("Not a remote name: " + add.name());
        }
        if (!GitRemote.validUrl(add.url())) {
            throw new IOException("Not a remote address: " + add.url());
        }
        run(repository, List.of("remote", "add", "--", add.name(), add.url()));
        try {
            run(repository, List.of("fetch", "--quiet", "--no-recurse-submodules", add.name()), NETWORK_TIMEOUT);
        } catch (IOException unreachable) {
            return "Added the remote " + add.name() + ", but could not fetch it: " + unreachable.getMessage();
        }
        return "Added the remote " + add.name() + " and fetched its branches.";
    }

    /** A block moves with the remote, since git renames its whole section of the configuration. */
    private String renameRemote(Path repository, CloneChange.RenameRemote rename) throws IOException {
        for (String name : List.of(rename.name(), rename.newName())) {
            if (!GitRemote.validName(name)) {
                throw new IOException("Not a remote name: " + name);
            }
        }
        // git moves every remote branch, one by one: stopped halfway, a large clone is left between the two names
        run(repository, List.of("remote", "rename", rename.name(), rename.newName()), NETWORK_TIMEOUT);
        return "Renamed the remote " + rename.name() + " to " + rename.newName() + ".";
    }

    /** The push address of a blocked remote is git's, so a plain git push from a terminal is refused too. */
    private String blockRemote(Path repository, CloneChange.BlockRemote block) throws IOException {
        String name = block.remote().name();
        if (!GitRemote.validName(name)) {
            throw new IOException("Not a remote name: " + name);
        }
        String push = "remote." + name + ".pushurl";
        String saved = "remote." + name + "." + GitRemote.SAVED_PUSH_URL;
        if (block.block()) {
            List<String> current = values(repository, push);
            if (current.contains(GitRemote.BLOCKED_URL)) {
                return name + " is already blocked against pushes.";
            }
            if (!current.isEmpty()) {
                unset(repository, saved);
                addAll(repository, saved, current);
            }
            unset(repository, push);
            run(repository, List.of("config", "--add", push, GitRemote.BLOCKED_URL));
            return "Blocked pushes to " + name + ": a push there, from here or a terminal, is refused.";
        }
        List<String> previous = values(repository, saved);
        unset(repository, push);
        if (!previous.isEmpty()) {
            addAll(repository, push, previous);
            unset(repository, saved);
        }
        return "Unblocked " + name + ": pushes go there again.";
    }

    /** Every value of a key of the clone's git configuration: a remote may push to several addresses. */
    private List<String> values(Path repository, String key) {
        try {
            return run(repository, List.of("config", "--get-all", key)).stream()
                    .filter(value -> !value.isBlank())
                    .toList();
        } catch (IOException unset) {
            return List.of();
        }
    }

    private void addAll(Path repository, String key, List<String> values) throws IOException {
        for (String value : values) {
            run(repository, List.of("config", "--add", key, value));
        }
    }

    private void unset(Path repository, String key) {
        try {
            run(repository, List.of("config", "--unset-all", key));
        } catch (IOException unset) {
            // Already unset: nothing to remove
        }
    }

    private String addWorktree(Path repository, CloneChange.AddWorktree add) throws IOException {
        if (!offered(add.branch()) || add.branch().chars().anyMatch(Character::isWhitespace)) {
            throw new IOException("Not a branch name: " + add.branch());
        }
        if (Files.exists(add.path(), LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException(add.path() + " already exists: remove it or pick another branch");
        }
        String folder = add.path().toAbsolutePath().normalize().toString();
        if (add.create()) {
            run(repository, List.of("check-ref-format", "--branch", add.branch()));
            run(repository, List.of("worktree", "add", "--quiet", "-b", add.branch(), "--", folder), HOOKS_TIMEOUT);
        } else {
            run(repository, List.of("worktree", "add", "--quiet", "--", folder, add.branch()), HOOKS_TIMEOUT);
        }
        return "Added a worktree for " + add.branch() + " in " + folder + ".";
    }

    /**
     * Checks and removes the worktrees, {@link #PARALLEL_REMOVALS} at once. One that is locked, that
     * changed branch since it was confirmed, or that {@code check} or git refuses is left, and the others still go. Fails with what was removed and why each one left when any is left.
     */
    private String removeWorktrees(
            Path repository,
            CloneChange.RemoveWorktrees remove,
            BiConsumer<Integer, Integer> progress,
            Kept.Check<GitWorktree> check)
            throws IOException {
        List<GitWorktree> worktrees = remove.worktrees();
        if (worktrees.isEmpty()) {
            throw new IOException("No worktree to remove");
        }
        List<GitWorktree> listed = worktrees(repository);
        List<Optional<IOException>> outcomes = runAll(
                worktrees,
                PARALLEL_REMOVALS,
                worktree -> removeWorktree(repository, worktree, listed, check),
                done -> progress.accept(done, worktrees.size()));
        int removed = 0;
        List<String> reasons = new ArrayList<>();
        for (int i = 0; i < outcomes.size(); i++) {
            Optional<IOException> outcome = outcomes.get(i);
            // Git first reads the entry of every worktree, and fails when another removal is deleting one
            if (outcome.isEmpty()
                    || (worktrees.size() > 1 && removedAlone(repository, worktrees.get(i), listed, check))) {
                removed++;
            } else {
                reasons.add(outcome.get().getMessage());
            }
        }
        remove.kept().forEach(kept -> reasons.add(kept.said()));
        int asked = worktrees.size() + remove.kept().size();
        if (reasons.isEmpty()) {
            return removed == 1
                    ? "Removed the worktree " + worktrees.getFirst().path() + "."
                    : "Removed " + removed + " worktrees.";
        }
        if (asked == 1) {
            throw new IOException(reasons.getFirst());
        }
        throw new IOException(
                "removed " + removed + " of " + asked + " worktrees, left: " + String.join("; ", reasons));
    }

    private boolean removedAlone(
            Path repository, GitWorktree worktree, List<GitWorktree> listed, Kept.Check<GitWorktree> check) {
        try {
            removeWorktree(repository, worktree, listed, check);
            return true;
        } catch (IOException stillRefused) {
            return false;
        }
    }

    /** Forced, so that uncommitted changes go too: the worktree must still be the one the user confirmed. */
    private void removeWorktree(
            Path repository, GitWorktree confirmed, List<GitWorktree> listed, Kept.Check<GitWorktree> check)
            throws IOException {
        Path path = confirmed.path();
        GitWorktree now = listed.stream()
                .filter(worktree -> worktree.path().equals(path))
                .findFirst()
                .orElseThrow(() -> new IOException(path + " is not a worktree any more: refresh the list"));
        if (now.main()) {
            throw new IOException("The main worktree is the clone itself: gh-luna does not remove it");
        }
        if (now.locked().isPresent()) {
            throw new IOException(path + " is locked: unlock it with git worktree unlock first");
        }
        // Without a branch, only the folder leads to its commits
        boolean same = now.branch().equals(confirmed.branch())
                && (now.branch().isPresent() || now.head().equals(confirmed.head()));
        if (!same) {
            throw new IOException(path + " changed since you confirmed: refresh the list and check it again");
        }
        if (Files.exists(path) && Files.isSameFile(repository, path)) {
            throw new IOException("The overview shows " + path + ": open another worktree first");
        }
        Optional<String> refusal = check.refusal(confirmed);
        if (refusal.isPresent()) {
            throw new IOException(new Kept(path.toString(), refusal.get()).said());
        }
        run(repository, List.of("worktree", "remove", "--force", "--", path.toString()));
    }

    /** Updates the checked-out branch from its upstream. Git refuses when that needs a merge commit. */
    public String pull(Path repository) throws IOException {
        return lastLine(
                run(repository, List.of("pull", "--ff-only", "--no-recurse-submodules"), NETWORK_TIMEOUT), "Pulled.");
    }

    /**
     * Brings {@code branch} up to its upstream without checking it out: the working tree and the branch checked out stay
     * as they are. Only a fast-forward: git refuses when the branch has commits its upstream lacks. The checked-out
     * branch is pulled instead.
     */
    public String updateBranch(Path repository, String branch) throws IOException {
        requireBranch(branch);
        if (branch.equals(status(repository).branch())) {
            return pull(repository);
        }
        String local = "refs/heads/" + branch;
        String before;
        try {
            before = lastLine(run(repository, List.of("rev-parse", "--verify", "--quiet", local)), "");
        } catch (IOException missing) {
            throw new IOException("No local branch " + branch + ": switch to it with u first", missing);
        }
        String remote = config(repository, "branch." + branch + ".remote");
        String merge = config(repository, "branch." + branch + ".merge");
        if (remote.isEmpty() || remote.equals(".") || remote.startsWith("-") || !merge.startsWith("refs/")) {
            throw new IOException(branch + " does not track a remote branch: nothing to update it from");
        }
        run(
                repository,
                List.of("fetch", "--quiet", "--no-recurse-submodules", remote, merge + ":" + local),
                NETWORK_TIMEOUT);
        String after = lastLine(run(repository, List.of("rev-parse", "--verify", "--quiet", local)), "");
        String upstream = remote + "/" + merge.substring(merge.startsWith("refs/heads/") ? "refs/heads/".length() : 0);
        if (after.equals(before)) {
            return branch + " is already up to date with " + upstream + ".";
        }
        String count = lastLine(run(repository, List.of("rev-list", "--count", before + ".." + after)), "0");
        return "Updated " + branch + " from " + upstream + ": " + count
                + (count.equals("1") ? " new commit." : " new commits.");
    }

    /** A value of the clone's git configuration, empty when unset. */
    private String config(Path repository, String key) {
        try {
            return lastLine(run(repository, List.of("config", "--get", key)), "");
        } catch (IOException unset) {
            return "";
        }
    }

    /** Checks out {@code branch}. Git creates a local branch from the remote one when only the remote has it. */
    public String switchTo(Path repository, String branch) throws IOException {
        requireBranch(branch);
        // Quiet: the changes git lists after a switch would have it look inside each submodule
        run(repository, List.of("switch", "--quiet", "--", branch), HOOKS_TIMEOUT);
        return "Switched to " + branch + ".";
    }

    /**
     * The same, but a branch the clone lacks is created from the one on {@code preferred} when it is there: git refuses
     * a bare name that two remotes have.
     */
    public String switchTo(Path repository, String branch, Optional<String> preferred) throws IOException {
        requireBranch(branch);
        if (preferred.isPresent() && commit(repository, "refs/heads/" + branch).isEmpty()) {
            requireRemote(preferred.get());
            String tracked = "refs/remotes/" + preferred.get() + "/" + branch;
            if (commit(repository, tracked).isPresent()) {
                run(repository, List.of("switch", "--quiet", "--create", branch, "--track", tracked), HOOKS_TIMEOUT);
                return "Switched to " + branch + ".";
            }
        }
        return switchTo(repository, branch);
    }

    /** The branch of a pull request made by {@link #checkOut}, by its name. */
    private static final Pattern PULL_BRANCH = Pattern.compile("pr/([1-9][0-9]{0,8})");

    /**
     * The commit {@link #checkOut} last put the branch of a pull request on. It tells that branch from one the user
     * named the same way, and a branch without work of its own from one with some. Kept out of {@code refs/remotes},
     * where a fetch prunes what the remote's branches lack.
     */
    private static String pullRef(int number) {
        return "refs/gh-luna/pull/" + number;
    }

    /** The pull request {@code branch} was made for by {@link #checkOut}. */
    private Optional<Integer> pullOf(Path repository, String branch) {
        Matcher matcher = PULL_BRANCH.matcher(branch);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        int number = Integer.parseInt(matcher.group(1));
        return commit(repository, pullRef(number)).map(_ -> number);
    }

    /** The commit {@code ref} points to, empty when the clone has no such ref. */
    private Optional<String> commit(Path repository, String ref) {
        try {
            return Optional.of(lastLine(run(repository, List.of("rev-parse", "--verify", "--quiet", ref)), ""))
                    .filter(sha -> !sha.isEmpty());
        } catch (IOException missing) {
            return Optional.empty();
        }
    }

    private boolean ancestor(Path repository, String older, String newer) {
        try {
            run(repository, List.of("merge-base", "--is-ancestor", older, newer));
            return true;
        } catch (IOException notAnAncestor) {
            return false;
        }
    }

    /**
     * Fetches a pull request and switches to it. Commits made here are never dropped: a branch that has some, and no
     * longer follows the pull request, is checked out as it is.
     */
    public String checkOut(Path repository, PullCheckout pull) throws IOException {
        requireRemote(pull.remote());
        return pull.branch().isPresent()
                ? checkOutBranch(repository, pull.remote(), pull.branch().get())
                : checkOutPull(repository, pull.remote(), pull.number());
    }

    private String checkOutBranch(Path repository, String remote, String branch) throws IOException {
        if (!offered(branch)) {
            throw new IOException("Not a branch name: " + branch);
        }
        String local = "refs/heads/" + branch;
        String tracked = "refs/remotes/" + remote + "/" + branch;
        String upstream = remote + "/" + branch;
        Optional<String> here = commit(repository, local);
        if (here.isPresent()) {
            String from = config(repository, "branch." + branch + ".remote");
            String merge = config(repository, "branch." + branch + ".merge");
            if (!from.equals(remote) || !merge.equals(local)) {
                throw new IOException("the local branch " + branch + " does not track " + upstream
                        + ": rename it, or set its upstream, first");
            }
        }
        run(
                repository,
                List.of("fetch", "--quiet", "--no-recurse-submodules", remote, "+" + local + ":" + tracked),
                NETWORK_TIMEOUT);
        if (here.isEmpty()) {
            // The remote is named: git refuses a bare branch name that two remotes have
            run(repository, List.of("switch", "--quiet", "--create", branch, "--track", tracked), HOOKS_TIMEOUT);
            return "On " + branch + ", a new branch that tracks " + upstream + ".";
        }
        switchTo(repository, branch);
        if (ancestor(repository, tracked, local)) {
            return "On " + branch + ", up to date with " + upstream + ".";
        }
        if (!ancestor(repository, local, tracked)) {
            return "On " + branch + ", not updated: it and " + upstream + " each have commits the other lacks.";
        }
        run(repository, List.of("merge", "--quiet", "--ff-only", tracked), HOOKS_TIMEOUT);
        return "On " + branch + ", updated from " + upstream + ".";
    }

    /**
     * The branch of a pull request whose head branch is on no remote of the clone. It tracks nothing, since GitHub
     * takes no push to {@code refs/pull}.
     */
    private String checkOutPull(Path repository, String remote, int number) throws IOException {
        String branch = PullCheckout.localBranch(number);
        String ref = pullRef(number);
        String fetched = "refs/gh-luna/fetched/" + number;
        Optional<String> here = commit(repository, "refs/heads/" + branch);
        Optional<String> before = commit(repository, ref);
        if (here.isPresent() && before.isEmpty()) {
            throw new IOException(
                    "the local branch " + branch + " was not made by gh-luna for #" + number + ": rename it first");
        }
        run(
                repository,
                List.of(
                        "fetch",
                        "--quiet",
                        "--no-recurse-submodules",
                        remote,
                        "+refs/pull/" + number + "/head:" + fetched),
                NETWORK_TIMEOUT);
        String head = commit(repository, fetched)
                .orElseThrow(() -> new IOException("git did not fetch #" + number + " from " + remote));
        // Only pr/<number> and its own ref stay: a fetch that is not used leaves nothing behind
        run(repository, List.of("update-ref", "-d", fetched));
        String message;
        if (here.isEmpty()) {
            run(repository, List.of("switch", "--quiet", "--no-track", "--create", branch, head), HOOKS_TIMEOUT);
            message = "On " + branch + ", a new branch with the commits of #" + number + ".";
        } else {
            // First as it is: git refuses here when another worktree has the branch
            switchTo(repository, branch);
            if (ancestor(repository, head, here.get())) {
                message = "On " + branch + ", up to date with #" + number + ".";
            } else if (here.equals(before) || ancestor(repository, here.get(), head)) {
                // Nothing of the user's is on it, so it follows a force-push too
                run(
                        repository,
                        List.of("switch", "--quiet", "--no-track", "--force-create", branch, head),
                        HOOKS_TIMEOUT);
                message = "On " + branch + ", updated to the latest commits of #" + number + ".";
            } else {
                return "On " + branch + ", not updated: it has commits of its own, and #" + number + " has moved on.";
            }
        }
        run(repository, List.of("update-ref", ref, head));
        return message;
    }

    /**
     * Makes the checked-out branch match its upstream: changes to tracked files and commits not pushed are dropped.
     * Untracked files stay: when the upstream tracks a path that is an untracked or ignored file here, the reset is
     * refused before it starts, since git would overwrite that file without asking. Git refuses when the branch has no
     * upstream.
     */
    public String reset(Path repository) throws IOException {
        return reset(repository, Optional.empty());
    }

    /**
     * As {@link #reset(Path)}, for what the user confirmed: refused when the clone is no longer as {@code confirmed}
     * shows it, since a file changed or a branch checked out since would be dropped without having been named.
     */
    public String reset(Path repository, Optional<GitStatus> confirmed) throws IOException {
        if (confirmed.isPresent() && !confirmed.get().sameWork(status(repository))) {
            throw new IOException("The clone changed since it was read, nothing was reset: press r to see it as it is");
        }
        List<String> inTheWay = resetWouldOverwrite(repository);
        if (!inTheWay.isEmpty()) {
            int shown = Math.min(3, inTheWay.size());
            String names = String.join(", ", inTheWay.subList(0, shown))
                    + (inTheWay.size() > shown ? " and " + (inTheWay.size() - shown) + " more" : "");
            throw new IOException("The upstream tracks untracked files here, which the reset would overwrite: " + names
                    + ". Move or remove them first");
        }
        return lastLine(
                run(repository, List.of("reset", "--hard", "@{upstream}"), HOOKS_TIMEOUT), "Reset to the upstream.");
    }

    /**
     * The untracked or ignored files a reset to the upstream would overwrite: paths the upstream adds that exist here
     * without being tracked, or that sit under a path that is such a file.
     */
    List<String> resetWouldOverwrite(Path repository) throws IOException {
        List<String> added = records(
                repository,
                List.of("diff", "--name-only", "--no-renames", "--diff-filter=A", "-z", "HEAD", "@{upstream}"));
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
        // Each path is matched as written, not as a pattern
        List<String> arguments = new ArrayList<>(List.of("--literal-pathspecs", "ls-files", "-z", "--"));
        arguments.addAll(present);
        List<String> tracked = records(repository, arguments);
        return present.stream().filter(path -> !tracked.contains(path)).toList();
    }

    /**
     * The path on disk that stands where the upstream adds {@code path}: a file or a link in the place of one of its
     * folders, else the path itself. A link to a folder counts: the reset would replace it with a folder.
     */
    static Optional<String> blocking(Path repository, String path) {
        int slash = path.indexOf('/');
        while (slash > 0) {
            String parent = path.substring(0, slash);
            Path onDisk = repository.resolve(parent);
            if (Files.isSymbolicLink(onDisk) || Files.isRegularFile(onDisk, LinkOption.NOFOLLOW_LINKS)) {
                return Optional.of(parent);
            }
            slash = path.indexOf('/', slash + 1);
        }
        if (Files.exists(repository.resolve(path), LinkOption.NOFOLLOW_LINKS)) {
            return Optional.of(path);
        }
        return Optional.empty();
    }

    /**
     * The branches to switch to or delete, local and remote, by name: a remote branch reads without its remote, and one
     * that is also local is listed once, with the remotes that have it. Sorted by name.
     */
    public List<GitBranch> branches(Path repository) throws IOException {
        List<String> lines = run(
                repository,
                List.of(
                        "for-each-ref",
                        "--format=%(refname)%09%(upstream:track,nobracket)%09%(worktreepath)%09%(objectname)",
                        "refs/heads",
                        "refs/remotes"));
        String here = lastLine(run(repository, List.of("rev-parse", "--show-toplevel")), "");
        return parseBranches(lines, here);
    }

    /**
     * Reads lines of a ref name, a tab, the local branch's tracking state ("gone" once its upstream is deleted), a tab,
     * then the folder of the worktree that has it checked out, a tab and the commit the ref points to. {@code here} is
     * this clone's own folder, whose branch is the checked-out one and not another worktree's.
     */
    static List<GitBranch> parseBranches(List<String> lines, String here) {
        Map<String, Boolean> local = new HashMap<>();
        Map<String, Boolean> gone = new HashMap<>();
        Map<String, String> worktrees = new HashMap<>();
        Map<String, List<String>> remotes = new HashMap<>();
        Map<String, String> tips = new HashMap<>();
        Map<String, String> remoteTips = new HashMap<>();
        for (String line : lines) {
            if (line.isBlank()) {
                continue;
            }
            String[] fields = line.split("\t", -1);
            String ref = fields[0].strip();
            String track = fields.length > 1 ? fields[1].strip() : "";
            String worktree = fields.length > 2 ? fields[2].strip() : "";
            String tip = fields.length > 3 ? fields[3].strip() : "";
            if (ref.startsWith("refs/heads/")) {
                String name = ref.substring("refs/heads/".length());
                if (offered(name)) {
                    local.put(name, true);
                    gone.put(name, track.equals("gone"));
                    if (!tip.isEmpty()) {
                        tips.put(name, tip);
                    }
                    if (!worktree.isEmpty() && !samePath(worktree, here)) {
                        worktrees.put(name, worktree);
                    }
                }
            } else if (ref.startsWith("refs/remotes/")) {
                String rest = ref.substring("refs/remotes/".length());
                int slash = rest.indexOf('/');
                String name = slash < 0 ? "" : rest.substring(slash + 1);
                if (offered(name)) {
                    remotes.computeIfAbsent(name, _ -> new ArrayList<>()).add(rest.substring(0, slash));
                    // Refs come sorted: a branch only on remotes reads the tip of the first remote that has it
                    if (!tip.isEmpty()) {
                        remoteTips.putIfAbsent(name, tip);
                    }
                }
            }
        }
        List<String> names = new ArrayList<>(local.keySet());
        remotes.keySet().stream().filter(name -> !local.containsKey(name)).forEach(names::add);
        return names.stream()
                .sorted()
                .map(name -> new GitBranch(
                        name,
                        local.containsKey(name),
                        remotes.getOrDefault(name, List.of()).stream()
                                .distinct()
                                .sorted()
                                .toList(),
                        gone.getOrDefault(name, false),
                        Optional.ofNullable(worktrees.get(name)),
                        Optional.ofNullable(tips.getOrDefault(name, remoteTips.get(name)))))
                .toList();
    }

    /** Git may write a folder with other separators or through a link: both sides are resolved before comparing. */
    private static boolean samePath(String one, String other) {
        if (other.isEmpty()) {
            return false;
        }
        try {
            return Path.of(one).toRealPath().equals(Path.of(other).toRealPath());
        } catch (IOException | RuntimeException unreadable) {
            return Path.of(one).normalize().equals(Path.of(other).normalize());
        }
    }

    /** A name git could read as an option never reaches it. */
    private static void requireRemote(String remote) throws IOException {
        if (remote.isBlank() || remote.startsWith("-")) {
            throw new IOException("Not a remote: " + remote);
        }
    }

    private static void requireBranch(String branch) throws IOException {
        if (branch.isBlank() || branch.startsWith("-")) {
            throw new IOException("Not a branch name: " + branch);
        }
    }

    /** A name git could read as an option is never offered, nor a remote's HEAD. */
    private static boolean offered(String name) {
        return !name.isEmpty() && !name.equals("HEAD") && !name.startsWith("-");
    }

    /**
     * The commits that only the refs {@code deletions} remove still reach: no other branch, remote branch, tag or the
     * checked-out commit has them, so the deletions lose them. Counted together: two branches that share commits lose
     * them only when both go.
     */
    public int lostCommits(Path repository, List<BranchDeletion> deletions) throws IOException {
        return lostCommits(repository, deletions, refs(repository));
    }

    /**
     * What each way to delete loses, as {@link #lostCommits} counts it, in the order of {@code choices}: the counts only
     * read, so they run side by side.
     */
    public List<Integer> lostByEach(Path repository, List<List<BranchDeletion>> choices) throws IOException {
        Set<String> present = refs(repository);
        List<Integer> lost = new ArrayList<>(choices.size());
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Integer>> counts = choices.stream()
                    .map(choice -> pool.submit(() -> lostCommits(repository, choice, present)))
                    .toList();
            for (Future<Integer> count : counts) {
                lost.add(count.get());
            }
        } catch (ExecutionException failure) {
            throw new IOException(failure.getCause().getMessage(), failure.getCause());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while counting the commits", interrupted);
        }
        return lost;
    }

    /** The local and remote branches of the clone, by full name. */
    private Set<String> refs(Path repository) throws IOException {
        return run(repository, List.of("for-each-ref", "--format=%(refname)", "refs/heads", "refs/remotes")).stream()
                .map(String::strip)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private int lostCommits(Path repository, List<BranchDeletion> deletions, Set<String> present) throws IOException {
        Set<String> deleted = deletions.stream()
                .flatMap(deletion -> deletion.refs().stream())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<String> going = deleted.stream().filter(present::contains).toList();
        if (going.isEmpty()) {
            return 0;
        }
        // The refs that stay are named by what is left out: naming each one overflows Windows' command line
        List<String> arguments = new ArrayList<>(List.of("rev-list", "--count"));
        arguments.addAll(going);
        arguments.add("--not");
        exclude(arguments, going, "refs/heads/", "--branches");
        // A remote's HEAD is another name of one of its branches, which may be going
        arguments.add("--exclude=*/HEAD");
        exclude(arguments, going, "refs/remotes/", "--remotes");
        arguments.addAll(List.of("--tags", "HEAD"));
        String count = lastLine(run(repository, arguments), "0");
        try {
            return Integer.parseInt(count);
        } catch (NumberFormatException unexpected) {
            throw new IOException("git rev-list gave no count: " + count, unexpected);
        }
    }

    /** Every ref under {@code prefix} but the {@code going} ones: git takes no ref name that holds a pattern. */
    private static void exclude(List<String> arguments, List<String> going, String prefix, String all) {
        going.stream()
                .filter(ref -> ref.startsWith(prefix))
                .map(ref -> "--exclude=" + ref.substring(prefix.length()))
                .forEach(arguments::add);
        arguments.add(all);
    }

    /**
     * Deletes the branches as {@link #deleteBranch} does, the remote ones side by side: each push waits on the network,
     * so a long list would otherwise take as many round trips as it has branches. The local branches go one after
     * another once their push is done, as two git processes deleting refs at once would meet on the packed refs lock. A
     * branch that fails does not stop the others. Fails with what was deleted and why the first failure happened when
     * any branch is left.
     */
    public String deleteBranches(Path repository, List<BranchDeletion> deletions) throws IOException {
        return deleteBranches(repository, deletions, List.of(), _ -> Optional.empty());
    }

    /**
     * The same, asking {@code check} about each branch just before it goes, on its remote first. The summary names those
     * it refuses, and the {@code kept} ones, which were marked but stay.
     */
    public String deleteBranches(
            Path repository, List<BranchDeletion> deletions, List<Kept> kept, Kept.Check<BranchDeletion> check)
            throws IOException {
        if (deletions.size() == 1 && kept.isEmpty()) {
            Optional<String> refusal = check.refusal(deletions.getFirst());
            if (refusal.isPresent()) {
                throw new IOException(refusal.get());
            }
            return deleteBranch(repository, deletions.getFirst());
        }
        return deleteAll(
                deletions,
                kept,
                check,
                deletion -> deleteRemote(repository, deletion),
                deletion -> deleteLocal(repository, deletion),
                BranchDeletion::branch,
                "branches");
    }

    /** One that must stay: the summary says why for each, as the reasons differ. */
    private static final class KeptException extends IOException {
        KeptException(String why) {
            super(why);
        }
    }

    /**
     * Runs the pushes that delete on the remote side by side, then deletes here, one after another, what each one let go.
     */
    private static <T> String deleteAll(
            List<T> deletions,
            List<Kept> kept,
            Kept.Check<T> check,
            Job<T> remote,
            Job<T> local,
            Function<T, String> name,
            String noun)
            throws IOException {
        Job<T> checked = deletion -> {
            Optional<String> refusal = check.refusal(deletion);
            if (refusal.isPresent()) {
                throw new KeptException(refusal.get());
            }
            remote.run(deletion);
        };
        List<Optional<IOException>> pushed = runAll(deletions, PARALLEL_PUSHES, checked, _ -> {});
        List<String> failed = new ArrayList<>(kept.stream().map(Kept::name).toList());
        List<String> reasons = new ArrayList<>(kept.stream().map(Kept::said).toList());
        boolean explained = false;
        for (int index = 0; index < deletions.size(); index++) {
            T deletion = deletions.get(index);
            Optional<IOException> failure = pushed.get(index);
            if (failure.isEmpty()) {
                try {
                    local.run(deletion);
                } catch (IOException refused) {
                    failure = Optional.of(refused);
                }
            }
            if (failure.isPresent()) {
                failed.add(name.apply(deletion));
                // Of git's own failures, often the same for all, the first alone
                boolean stays = failure.get() instanceof KeptException;
                if (stays || !explained) {
                    reasons.add(new Kept(name.apply(deletion), failure.get().getMessage()).said());
                    explained |= !stays;
                }
            }
        }
        if (!failed.isEmpty()) {
            int asked = deletions.size() + kept.size();
            throw new IOException("deleted " + (asked - failed.size()) + " of " + asked + " " + noun + ", "
                    + String.join(", ", failed) + " left (" + String.join("; ", reasons) + ")");
        }
        return "Deleted " + deletions.size() + " " + noun + ".";
    }

    /** One unit of a bulk operation: it fails with the reason it could not be done. */
    @FunctionalInterface
    private interface Job<T> {
        void run(T item) throws IOException;
    }

    /**
     * Runs the jobs, at most {@code limit} at once: how each one ended, in the order of {@code items}. {@code finished}
     * hears how many have ended, from the thread that ended one.
     */
    private static <T> List<Optional<IOException>> runAll(List<T> items, int limit, Job<T> job, IntConsumer finished)
            throws IOException {
        Semaphore slots = new Semaphore(limit);
        AtomicInteger ended = new AtomicInteger();
        List<Optional<IOException>> outcomes = new ArrayList<>(items.size());
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Optional<IOException>>> jobs = new ArrayList<>(items.size());
            for (T item : items) {
                jobs.add(pool.submit(() -> {
                    slots.acquire();
                    try {
                        job.run(item);
                        return Optional.<IOException>empty();
                    } catch (IOException failure) {
                        return Optional.of(failure);
                    } finally {
                        slots.release();
                        finished.accept(ended.incrementAndGet());
                    }
                }));
            }
            for (Future<Optional<IOException>> pushed : jobs) {
                outcomes.add(pushed.get());
            }
        } catch (ExecutionException failure) {
            throw new IOException(failure.getCause().getMessage(), failure.getCause());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while deleting on the remote", interrupted);
        }
        return outcomes;
    }

    /**
     * Deletes the branch on its remote first, then here: when the remote refuses, nothing is deleted. The local branch
     * goes even when no other branch has its commits; {@link #lostCommits} tells how many that loses.
     */
    public String deleteBranch(Path repository, BranchDeletion deletion) throws IOException {
        deleteRemote(repository, deletion);
        deleteLocal(repository, deletion);
        return "Deleted " + deletion.branch() + " " + deletion.where() + ".";
    }

    /**
     * Pushes the deletion of the branch to its remote, if it has one. The remote refuses when the branch moved since the
     * last fetch: its new commits were never counted among the ones lost. A branch the remote no longer has, as GitHub
     * deletes some once merged, is one deleted. Its ref here goes with it.
     */
    private void deleteRemote(Path repository, BranchDeletion deletion) throws IOException {
        if (deletion.remote().isEmpty()) {
            return;
        }
        String remote = deletion.remote().get();
        String branch = "refs/heads/" + deletion.branch();
        String tracking = "refs/remotes/" + remote + "/" + deletion.branch();
        // The commit is named: git finds none by itself in a clone of one branch, whose remote does not track the
        // others
        Optional<String> seen = commit(repository, tracking);
        try {
            run(
                    repository,
                    List.of(
                            "-c",
                            REFS_LOCK,
                            "push",
                            "--quiet",
                            "--no-recurse-submodules",
                            "--force-with-lease=" + branch
                                    + seen.map(sha -> ":" + sha).orElse(""),
                            "--delete",
                            remote,
                            branch),
                    NETWORK_TIMEOUT);
        } catch (UntrustedFolderException untrusted) {
            throw untrusted;
        } catch (IOException refused) {
            Optional<String> there = remoteCommit(repository, remote, branch, refused);
            if (there.isPresent() && !there.equals(seen)) {
                throw new IOException(
                        deletion.branch() + " has other commits on " + remote + " now: fetch, then delete it again",
                        refused);
            }
            if (there.isPresent()) {
                throw refused;
            }
        }
        if (commit(repository, tracking).isPresent()) {
            run(repository, List.of("-c", REFS_LOCK, "update-ref", "-d", tracking));
        }
    }

    /** Refs are deleted side by side: each waits longer than git's default second for the packed refs lock. */
    private static final String REFS_LOCK = "core.packedRefsTimeout=" + PACKED_REFS_TIMEOUT.toMillis();

    /** The commit of {@code branch} on the remote now, or empty when it has none. Fails with {@code refused} unread. */
    private Optional<String> remoteCommit(Path repository, String remote, String branch, IOException refused)
            throws IOException {
        try {
            return run(repository, List.of("ls-remote", "--quiet", remote, branch), NETWORK_TIMEOUT).stream()
                    .map(line -> line.split("\t", 2))
                    .filter(parts -> parts.length == 2 && parts[1].strip().equals(branch))
                    .map(parts -> parts[0].strip())
                    .findFirst();
        } catch (IOException unread) {
            refused.addSuppressed(unread);
            throw refused;
        }
    }

    /** Deletes the local branch, if asked, and the ref of its pull request. */
    private void deleteLocal(Path repository, BranchDeletion deletion) throws IOException {
        if (deletion.local()) {
            run(repository, List.of("branch", "--quiet", "-D", "--", deletion.branch()));
            Optional<Integer> pull = pullOf(repository, deletion.branch());
            if (pull.isPresent()) {
                run(repository, List.of("update-ref", "-d", pullRef(pull.get())));
            }
        }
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
        } catch (UntrustedFolderException unknown) {
            // Not asked: a clone is never deleted on the guess that its remote is gone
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
        return records(repository, List.of("ls-files", "--cached", "--others", "--exclude-standard", "-z")).stream()
                .distinct()
                .toList();
    }

    /**
     * The lines of the working tree's files that hold {@code text}, tracked or not, without the ignored files and the
     * binary ones: the files {@link #files} lists. The text is matched as typed, not as a pattern, and case is ignored
     * unless it holds a capital. At most {@code limit} lines are read: git is stopped past them.
     */
    public GrepMatch.Found grep(Path repository, String text, int limit) throws IOException {
        if (text.isBlank()) {
            return new GrepMatch.Found(List.of(), false);
        }
        guard(repository);
        List<String> command = new ArrayList<>(List.of(
                executable,
                "-c",
                "submodule.recurse=false",
                "-c",
                "core.quotePath=false",
                "grep",
                "--untracked",
                "--full-name",
                "--no-color",
                "-I",
                "-n",
                // A user's grep.column would put another number before each line
                "--no-column",
                "-z",
                "-F"));
        if (text.equals(text.toLowerCase(Locale.ROOT))) {
            command.add("-i");
        }
        command.addAll(List.of("-e", text, "--"));
        Map<String, String> environment = quiet();
        Processes.Head head;
        try {
            head = Processes.head(command, Optional.of(repository), environment, limit, TIMEOUT);
        } catch (Processes.TimedOut late) {
            throw new IOException("git grep did not finish in time", late);
        }
        // git grep exits with 1 when nothing matches, and above that when it failed
        if (!head.cut() && head.exitCode() > 1) {
            throw new IOException("git grep failed");
        }
        return new GrepMatch.Found(parseGrep(head.lines()), head.cut());
    }

    /** Reads lines of {@code git grep -n -z}: the path, a NUL, the line's number, a NUL, then the line. */
    static List<GrepMatch> parseGrep(List<String> lines) {
        List<GrepMatch> matches = new ArrayList<>(lines.size());
        for (String line : lines) {
            int first = line.indexOf('\0');
            int second = first < 0 ? -1 : line.indexOf('\0', first + 1);
            if (second < 0) {
                continue;
            }
            try {
                int number = Integer.parseInt(line.substring(first + 1, second));
                matches.add(new GrepMatch(line.substring(0, first), number, line.substring(second + 1)));
            } catch (NumberFormatException unreadable) {
                // A path with a line break in it: the rest of its line is skipped
            }
        }
        return matches;
    }

    /**
     * Creates {@code branch} from the checked-out commit and switches to it. Changes not committed come along. Git
     * refuses a name it would not take, or one a branch already has.
     */
    public String createBranch(Path repository, String branch) throws IOException {
        requireBranch(branch);
        run(repository, List.of("check-ref-format", "--branch", branch));
        run(repository, List.of("switch", "--quiet", "--create", branch));
        return "Created " + branch + " and switched to it.";
    }

    public void discard(Path repository, GitStatus confirmed, List<String> paths) throws IOException {
        GitStatus current = status(repository);
        if (!confirmed.sameWork(current) || !confirmed.origins().equals(current.origins())) {
            throw new IOException("Changes have moved. Review them again");
        }
        List<String> restore = new ArrayList<>(
                List.of("--literal-pathspecs", "restore", "--source=HEAD", "--staged", "--worktree", "--"));
        List<String> clean = new ArrayList<>(List.of("--literal-pathspecs", "clean", "-f", "--"));
        List<String> modules = submodules(repository);
        for (String path : paths) {
            FileChange change = current.files().get(path);
            if (change == null
                    || change == FileChange.CONFLICTED
                    || modules.contains(path)
                    || path.endsWith("/")
                    || blocking(repository, path)
                            .filter(parent -> !parent.equals(path))
                            .isPresent()
                    || Files.isDirectory(repository.resolve(path), LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Cannot discard " + path);
            }
            if (change == FileChange.UNTRACKED) {
                clean.add(path);
            } else {
                restore.add(path);
                if (change == FileChange.RENAMED) {
                    String old = current.origins().get(path);
                    if (old == null || blocking(repository, old).isPresent()) {
                        throw new IOException("Cannot safely restore the original name of " + path);
                    }
                    restore.add(old);
                }
            }
        }
        if (restore.size() > 6) {
            run(repository, restore);
        }
        if (clean.size() > 4) {
            run(repository, clean);
        }
    }

    public record Head(String branch, String sha, String message, Optional<String> pushed) {}

    public Head amendHead(Path repository) throws IOException {
        GitStatus git = status(repository);
        String sha = commit(repository, "HEAD").orElseThrow(() -> new IOException("No commit to amend"));
        String message = lastMessage(repository).orElseThrow(() -> new IOException("Cannot read the last message"));
        return new Head(git.branch(), sha, message, git.upstream().filter(_ -> git.ahead() == 0));
    }

    public record Lease(String branch, String remote, String local, String expected, List<String> lost) {}

    /** Only a branch rewrite whose previous tip contained the upstream can replace it. */
    public Lease lease(Path repository, String branch, String remote) throws IOException {
        requireRemote(remote);
        GitStatus git = status(repository);
        String ref = "refs/heads/" + branch;
        if (!git.branch().equals(branch)
                || git.ahead() == 0
                || git.behind() == 0
                || !config(repository, "branch." + branch + ".remote").equals(remote)
                || !config(repository, "branch." + branch + ".merge").equals(ref)
                || config(repository, "remote." + remote + ".pushurl").equals(GitRemote.BLOCKED_URL)
                || run(repository, List.of("remote", "get-url", "--push", "--all", remote))
                                .size()
                        != 1) {
            throw new IOException("Cannot replace this upstream");
        }
        String local = commit(repository, "HEAD").orElseThrow();
        String expected = commit(repository, "@{upstream}").orElseThrow();
        List<String> log = run(repository, List.of("reflog", "show", "-n", "2", "--format=%H %gs", ref));
        if (log.size() != 2
                || !(log.getFirst().startsWith(local + " commit (amend):")
                        || log.getFirst().startsWith(local + " rebase (finish):"))
                || !ancestor(repository, expected, log.getLast().split(" ")[0])) {
            throw new IOException("The branch diverged. Resolve it in a terminal");
        }
        List<String> lost =
                run(repository, List.of("log", "--no-show-signature", "--format=%h %s", local + ".." + expected));
        if (lost.size() != git.behind()) throw new IOException("Refresh the clone before pushing");
        return new Lease(branch, remote, local, expected, lost);
    }

    public void pushWithLease(Path repository, Lease confirmed) throws IOException {
        if (!confirmed.equals(lease(repository, confirmed.branch(), confirmed.remote())))
            throw new IOException("Branch changed. Review the push again");
        String ref = "refs/heads/" + confirmed.branch();
        run(
                repository,
                List.of(
                        "push",
                        "--quiet",
                        "--no-recurse-submodules",
                        "--no-follow-tags",
                        "--force-with-lease=" + ref + ":" + confirmed.expected(),
                        confirmed.remote(),
                        confirmed.local() + ":" + ref),
                NETWORK_TIMEOUT);
    }

    /**
     * Commits {@code paths}, as they are in the working tree, with {@code message}: new, changed and deleted files
     * alike, and a renamed file with the path it had. Other changes stay out, staged or not. With no path, every change
     * is committed. Git's own hooks run. Returns the new commit's short id.
     */
    public String commit(Path repository, String message, List<String> paths) throws IOException {
        return commit(repository, message, paths, Optional.empty());
    }

    public String commit(Path repository, String message, List<String> paths, Optional<Head> amend) throws IOException {
        if (message.isBlank()) {
            throw new IOException("A commit needs a message");
        }
        List<String> commit = new ArrayList<>(List.of("commit", "--quiet", "--cleanup=whitespace", "-m", message));
        if (amend.isPresent()) {
            if (!amend.get().equals(amendHead(repository)))
                throw new IOException("HEAD changed. Open the composer again");
            if (paths.isEmpty() && message.equals(amend.get().message())) throw new IOException("Nothing to amend");
            commit.add("--amend");
        }
        // Staging a submodule has git look inside it, under its own configuration: gh-luna leaves submodules to git
        List<String> submodules = submodules(repository);
        if (paths.isEmpty() && amend.isPresent()) {
            commit.add("--only");
        } else if (paths.isEmpty()) {
            List<String> add = new ArrayList<>(List.of("add", "--all"));
            if (!submodules.isEmpty()) {
                add.addAll(List.of("--", ":(top)"));
                submodules.forEach(path -> add.add(":(top,literal,exclude)" + path));
            }
            run(repository, add);
        } else {
            Optional<String> submodule =
                    paths.stream().filter(submodules::contains).findFirst();
            if (submodule.isPresent()) {
                throw new IOException(submodule.get() + " is a submodule: commit it with git");
            }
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
        run(repository, commit, HOOKS_TIMEOUT);
        return lastLine(run(repository, List.of("rev-parse", "--short", "HEAD")), "");
    }

    /** The paths of the submodules the index holds: entries of mode 160000, a commit of another repository. */
    private List<String> submodules(Path repository) throws IOException {
        return records(repository, List.of("ls-files", "--stage", "-z")).stream()
                .filter(entry -> entry.startsWith("160000 "))
                .map(entry -> entry.substring(entry.indexOf('\t') + 1))
                .toList();
    }

    /** Why the branch of a pull request is not pushed: it would be a new branch, not a change to the pull request. */
    public static String noPush(String branch, int number) {
        return branch + " holds #" + number + " and a push would not reach it: create a branch with b to push yours";
    }

    /**
     * Pushes the checked-out branch: to its upstream when it has one, otherwise to a branch of the same name on {@code
     * remote}, which becomes its upstream.
     */
    public String push(Path repository, String remote) throws IOException {
        return push(repository, remote, false);
    }

    /**
     * As {@link #push(Path, String)}, but with {@code chosen} the user picked {@code remote}: a branch that tracks
     * another remote is pushed there under its own name, and keeps tracking the one it had.
     */
    public String push(Path repository, String remote, boolean chosen) throws IOException {
        if (chosen && hasUpstream(repository)) {
            String branch = status(repository).branch();
            String tracked = config(repository, "branch." + branch + ".remote");
            if (!tracked.equals(remote)) {
                requireRemote(remote);
                run(
                        repository,
                        List.of("push", "--quiet", "--no-recurse-submodules", remote, "HEAD:refs/heads/" + branch),
                        NETWORK_TIMEOUT);
                return "Pushed " + branch + " to " + remote + "; it still tracks " + tracked + ".";
            }
        }
        if (hasUpstream(repository)) {
            List<String> push = new ArrayList<>(List.of("push", "--quiet", "--no-recurse-submodules"));
            String branch = checkedOut(repository).orElse("");
            String tracked = config(repository, "branch." + branch + ".remote");
            String merge = config(repository, "branch." + branch + ".merge");
            // Named: a user's push.default or remote.pushDefault would push other branches, or to another remote than
            // the one confirmed. An upstream of another name is left to git, which refuses it unless told otherwise
            if (merge.equals("refs/heads/" + branch) && !tracked.isEmpty() && !tracked.startsWith("-")) {
                push.addAll(List.of(tracked, "HEAD:" + merge));
            }
            run(repository, push, NETWORK_TIMEOUT);
            return "Pushed.";
        }
        requireRemote(remote);
        GitStatus status = status(repository);
        if (status.pull().isPresent()) {
            throw new IOException(noPush(status.branch(), status.pull().get()));
        }
        run(
                repository,
                List.of("push", "--quiet", "--no-recurse-submodules", "--set-upstream", remote, "HEAD"),
                NETWORK_TIMEOUT);
        return "Pushed to " + remote + ", which the branch now tracks.";
    }

    /**
     * The tags of the clone, the newest first, each with whether {@code remote} has it. A remote git cannot read leaves
     * every tag {@link Tag.Remote#UNKNOWN}, with git's reason.
     */
    public Tag.Local tags(Path repository, String remote) throws IOException {
        List<Tag> tags = parseTags(run(
                repository,
                List.of(
                        "for-each-ref",
                        "--sort=-creatordate",
                        "--format=%(refname:strip=2)%09%(objecttype)%09%(objectname)%09%(*objectname)%09"
                                + "%(creatordate:unix)",
                        "refs/tags")));
        if (remote.isBlank() || remote.startsWith("-")) {
            return new Tag.Local(unknown(tags), remote, Optional.of("Not a remote: " + remote));
        }
        List<String> remoteTags;
        try {
            remoteTags = run(repository, List.of("ls-remote", "--quiet", "--tags", remote), NETWORK_TIMEOUT);
        } catch (IOException unreachable) {
            return new Tag.Local(unknown(tags), remote, Optional.of(unreachable.getMessage()));
        }
        return new Tag.Local(onRemote(tags, remoteTags), remote, Optional.empty());
    }

    private static List<Tag> unknown(List<Tag> tags) {
        return tags.stream().map(tag -> tag.withRemote(Tag.Remote.UNKNOWN)).toList();
    }

    /**
     * Reads lines of a tag's name, its object's type, its object, the commit an annotation points to, and its date in
     * seconds, each after a tab. A tag whose name git could read as an option is left out.
     */
    static List<Tag> parseTags(List<String> lines) {
        List<Tag> tags = new ArrayList<>();
        for (String line : lines) {
            String[] fields = line.split("\t", -1);
            if (fields.length < 5 || !offered(fields[0].strip())) {
                continue;
            }
            boolean annotated = fields[1].strip().equals("tag");
            String commit = annotated ? fields[3].strip() : fields[2].strip();
            Optional<Instant> date;
            try {
                date = Optional.of(Instant.ofEpochSecond(Long.parseLong(fields[4].strip())));
            } catch (NumberFormatException unreadable) {
                date = Optional.empty();
            }
            tags.add(new Tag(fields[0].strip(), commit, date, annotated, Optional.empty()));
        }
        return tags;
    }

    /**
     * Where each tag stands against the lines of {@code git ls-remote --tags}: a commit, a tab, then the tag's ref, and
     * for an annotated tag a second line whose ref ends in {@code ^{}} with the commit it points to.
     */
    static List<Tag> onRemote(List<Tag> tags, List<String> remoteLines) {
        Map<String, String> objects = new HashMap<>();
        Map<String, String> commits = new HashMap<>();
        for (String line : remoteLines) {
            String[] fields = line.split("\t", -1);
            if (fields.length < 2 || !fields[1].startsWith("refs/tags/")) {
                continue;
            }
            String ref = fields[1].strip().substring("refs/tags/".length());
            if (ref.endsWith("^{}")) {
                commits.put(ref.substring(0, ref.length() - 3), fields[0].strip());
            } else {
                objects.put(ref, fields[0].strip());
            }
        }
        return tags.stream()
                .map(tag -> {
                    if (!objects.containsKey(tag.name())) {
                        return tag.withRemote(Tag.Remote.MISSING);
                    }
                    String commit = commits.getOrDefault(tag.name(), objects.get(tag.name()));
                    return tag.withRemote(commit.equals(tag.commit()) ? Tag.Remote.PUSHED : Tag.Remote.MOVED);
                })
                .toList();
    }

    /**
     * Tags {@code commit}, or the checked-out commit when empty: annotated with {@code message} when there is one,
     * lightweight otherwise. Git refuses a name it would not take, or one a tag already has.
     */
    public String createTag(Path repository, String name, Optional<String> commit, Optional<String> message)
            throws IOException {
        if (!offered(name) || name.chars().anyMatch(Character::isWhitespace)) {
            throw new IOException("Not a tag name: " + name);
        }
        if (commit.filter(sha -> !SHA.matcher(sha).matches()).isPresent()) {
            throw new IOException("Not a commit: " + commit.get());
        }
        run(repository, List.of("check-ref-format", "refs/tags/" + name));
        List<String> arguments = new ArrayList<>(List.of("tag"));
        // A user's tag.gpgSign would make a lightweight tag a signed one, and open an editor for its message
        arguments.addAll(message.filter(text -> !text.isBlank())
                .map(text -> List.of("--annotate", "--cleanup=whitespace", "--message", text))
                .orElse(List.of("--no-sign")));
        arguments.add("--");
        arguments.add(name);
        arguments.add(commit.orElse("HEAD"));
        run(repository, arguments);
        String at = lastLine(run(repository, List.of("rev-parse", "--short", "refs/tags/" + name + "^{commit}")), "");
        return "Created the tag " + name + " on " + at + ".";
    }

    /** Pushes the tag {@code name} to {@code remote}, and nothing else: no branch, no other tag. */
    public String pushTag(Path repository, String remote, String name) throws IOException {
        requireRemote(remote);
        if (!offered(name)) {
            throw new IOException("Not a tag name: " + name);
        }
        String ref = "refs/tags/" + name;
        run(
                repository,
                List.of("push", "--quiet", "--no-recurse-submodules", remote, ref + ":" + ref),
                NETWORK_TIMEOUT);
        return "Pushed the tag " + name + " to " + remote + ".";
    }

    /**
     * Deletes the tags as {@link #deleteTag} does, the remote ones side by side as {@link #deleteBranches} pushes, then
     * the clone's one after another. A tag that fails does not stop the others. Fails with what was deleted and why the
     * first failure happened when any tag is left.
     */
    public String deleteTags(Path repository, List<TagDeletion> deletions) throws IOException {
        if (deletions.size() == 1) {
            return deleteTag(repository, deletions.getFirst());
        }
        return deleteAll(
                deletions,
                List.of(),
                _ -> Optional.empty(),
                deletion -> deleteRemoteTag(repository, deletion),
                deletion -> deleteLocalTag(repository, deletion),
                TagDeletion::tag,
                "tags");
    }

    /** Deletes the tag on its remote first, then here: when the remote refuses, the clone keeps its tag. */
    public String deleteTag(Path repository, TagDeletion deletion) throws IOException {
        deleteRemoteTag(repository, deletion);
        deleteLocalTag(repository, deletion);
        return "Deleted the tag " + deletion.tag() + " " + deletion.where() + ".";
    }

    private void deleteRemoteTag(Path repository, TagDeletion deletion) throws IOException {
        if (deletion.remote().isPresent()) {
            run(
                    repository,
                    List.of(
                            "push",
                            "--quiet",
                            "--no-recurse-submodules",
                            deletion.remote().get(),
                            ":refs/tags/" + deletion.tag()),
                    NETWORK_TIMEOUT);
        }
    }

    private void deleteLocalTag(Path repository, TagDeletion deletion) throws IOException {
        if (deletion.local()) {
            run(repository, List.of("tag", "--delete", "--", deletion.tag()));
        }
    }

    /** The message of the checked-out commit, empty in a repository without a commit. */
    public Optional<String> lastMessage(Path repository) {
        try {
            String message = String.join(
                            "\n", run(repository, List.of("log", "-1", "--no-show-signature", "--format=%B")))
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
        return diff(repository, "HEAD");
    }

    private List<FileDiff> diff(Path repository, String base) throws IOException {
        List<String> arguments = new ArrayList<>(List.of(
                "-c",
                "core.quotePath=false",
                "diff",
                base,
                "--ignore-submodules=dirty",
                "--submodule=short",
                "--no-color",
                "--no-ext-diff",
                "--no-textconv",
                "--find-renames"));
        arguments.addAll(LocalDiff.PREFIXES);
        List<FileDiff> files = new ArrayList<>(LocalDiff.parse(run(repository, arguments)));
        List<String> untracked =
                records(repository, List.of("ls-files", "--others", "--exclude-standard", "-z")).stream()
                        .sorted()
                        .toList();
        for (String path : untracked) {
            files.add(LocalDiff.untracked(path, readable(repository, path)));
        }
        return files;
    }

    /**
     * What was done in the worktree of a task since it began, committed or not. Read-only, without the network.
     *
     * @throws IOException when {@code worktree} is gone: the clone around it or beside it never answers instead
     */
    public TaskWork work(Path worktree) throws IOException {
        // Git would look for a repository in the folders above
        if (!Files.isRegularFile(worktree.resolve(".git"), LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("There is no worktree at " + worktree);
        }
        String head = lastLine(run(worktree, List.of("rev-parse", "--verify", "HEAD")), "");
        Optional<String> base = workBase(worktree, head);
        GitLog commits = base.isEmpty() || base.get().equals(head)
                ? new GitLog(List.of(), Map.of(), false, Set.of(), List.of())
                : log(worktree, List.of("--topo-order"), List.of(head, "^" + base.get()));
        return new TaskWork(base, head, commits, diff(worktree, base.orElse(head)));
    }

    /** A move of HEAD that made a commit, unlike a checkout, a reset or a fast-forward, which go to one there is. */
    private static final Pattern COMMITTED = Pattern.compile(
            "(commit|cherry-pick|revert|am)\\b.*|(rebase|pull)\\b.*\\((pick|reword|edit|squash|fixup|continue)\\): .*",
            Pattern.DOTALL);

    /**
     * The commit the work in {@code worktree} is on top of. The worktree has a reflog of its own, from its creation on:
     * the first commit made there that {@code head} still has tells it, whatever branch the agent switched to or
     * rebased on, and without one nothing is committed. A default branch merged since moves it up. Empty when the
     * reflog does not go back to the creation.
     */
    private Optional<String> workBase(Path worktree, String head) throws IOException {
        List<String[]> moves = records(
                        worktree,
                        List.of(
                                "log",
                                "-g",
                                "-z",
                                "--no-patch",
                                "--no-color",
                                "--no-show-signature",
                                "--format=%H%x1f%gs",
                                "HEAD",
                                "--"))
                .stream()
                .map(move -> move.split("\u001f", 2))
                .toList();
        // Git gives the creation of a worktree no reason
        if (moves.isEmpty() || moves.getLast().length < 2 || !moves.getLast()[1].isBlank()) {
            return Optional.empty();
        }
        if (head.equals(moves.getLast()[0])) {
            return Optional.of(head);
        }
        Set<String> added = new HashSet<>(run(worktree, List.of("rev-list", head, "^" + moves.getLast()[0], "--")));
        Optional<String> first = moves.reversed().stream()
                .filter(move ->
                        added.contains(move[0]) && COMMITTED.matcher(move[1]).matches())
                .map(move -> move[0])
                .findFirst();
        if (first.isEmpty()) {
            return Optional.of(head);
        }
        Optional<String> base = commit(worktree, first.get() + "^");
        return base.isEmpty() ? base : Optional.of(mergedSince(worktree, base.get(), head));
    }

    /** {@code base}, or the newer commit of a remote's default branch that {@code head} was brought up to. */
    private String mergedSince(Path worktree, String base, String head) throws IOException {
        String newest = base;
        for (String tip : run(worktree, List.of("for-each-ref", "--format=%(objectname)", "refs/remotes/*/HEAD"))) {
            Optional<String> shared = mergeBase(worktree, head, tip);
            // All of it is in the default branch once it was merged there: it is still the work of the task
            if (shared.isPresent()
                    && !shared.get().equals(head)
                    && !shared.get().equals(newest)
                    && ancestor(worktree, newest, shared.get())) {
                newest = shared.get();
            }
        }
        return newest;
    }

    private Optional<String> mergeBase(Path repository, String one, String other) {
        try {
            return Optional.of(lastLine(run(repository, List.of("merge-base", one, other)), ""))
                    .filter(sha -> !sha.isEmpty());
        } catch (IOException unrelated) {
            return Optional.empty();
        }
    }

    /**
     * Who last changed each line of {@code path} as it is in the working tree: lines changed and not committed carry a
     * sha of zeros. Git refuses a file it does not track.
     */
    public Blame blame(Path repository, String path) throws IOException {
        return GitBlame.parse(run(repository, List.of("blame", "--porcelain", "--", path)));
    }

    /**
     * The commits of the clone from {@code ref} back, or of every local and remote branch, every tag and the checked-out
     * commit when empty: {@link GitLog#PAGE} of them after the first {@code skip}. The stashes and gh-luna's own refs
     * are left out. Read-only, without the network.
     */
    public GitLog log(Path repository, Optional<GitLog.Ref> ref, int skip) throws IOException {
        return log(repository, List.of("--topo-order", "--skip=" + Math.max(0, skip)), logged(repository, ref));
    }

    /**
     * The commits {@link #log} lists whose message holds {@code text}, ignoring case: {@link GitLog#PAGE} of them after
     * the first {@code skip} found. Read-only, without the network.
     */
    public GitLog search(Path repository, Optional<GitLog.Ref> ref, String text, int skip) throws IOException {
        return log(
                repository,
                List.of(
                        "--topo-order",
                        "--skip=" + Math.max(0, skip),
                        "--fixed-strings",
                        "--regexp-ignore-case",
                        "--grep=" + text),
                logged(repository, ref));
    }

    /** The commits {@code refs} point to, without their history. Read-only, without the network. */
    public GitLog pointedTo(Path repository, List<GitLog.Ref> refs) throws IOException {
        return log(
                repository,
                List.of("--no-walk"),
                refs.stream().map(GitLog.Ref::fullName).toList());
    }

    /** What a log walks from: {@code ref}, or every branch, every tag and the checked-out commit. */
    private List<String> logged(Path repository, Optional<GitLog.Ref> ref) {
        if (ref.isPresent()) {
            return List.of(ref.get().fullName());
        }
        List<String> all = new ArrayList<>(List.of("--branches", "--remotes", "--tags"));
        // Git refuses HEAD in a repository without a commit
        if (commit(repository, "HEAD").isPresent()) {
            all.add("HEAD");
        }
        return all;
    }

    private GitLog log(Path repository, List<String> options, List<String> from) throws IOException {
        List<String> arguments = new ArrayList<>(List.of(
                "log",
                "-z",
                "--no-patch",
                "--no-color",
                // A user's log.showSignature would run gpg on each commit and print its words among the records
                "--no-show-signature",
                "--encoding=UTF-8",
                "--decorate=full",
                "--decorate-refs=HEAD",
                "--decorate-refs=refs/heads/",
                "--decorate-refs=refs/remotes/",
                "--decorate-refs=refs/tags/",
                "--format=" + GitLog.FORMAT,
                "--max-count=" + (GitLog.PAGE + 1)));
        arguments.addAll(options);
        arguments.addAll(from);
        arguments.add("--");
        List<String> page = records(repository, arguments);
        return GitLog.parse(
                page, GitLog.PAGE, shallow(repository), logRefs(repository), localSignatures(repository, page));
    }

    // %G? runs the configured verifier. Raw headers tell us whether a signature exists without starting it.
    private Map<String, Signature> localSignatures(Path repository, List<String> page) {
        if (page.isEmpty()) {
            return Map.of();
        }
        List<String> hashes = page.stream()
                .limit(GitLog.PAGE)
                .map(record -> record.split("\u001f", 2)[0])
                .filter(hash -> hash.matches("[0-9a-f]{40}|[0-9a-f]{64}"))
                .toList();
        List<String> args = new ArrayList<>(List.of(
                "log",
                "--no-show-signature",
                "--no-color",
                "--no-patch",
                "--no-decorate",
                "--pretty=raw",
                "-z",
                "--max-count=" + (GitLog.PAGE + 1)));
        args.addAll(hashes);
        args.addAll(List.of("--not", "--remotes", "--"));
        Map<String, Signature> signatures = new HashMap<>();
        try {
            guard(repository);
            Processes.Result result = execute(repository, args, TIMEOUT, false);
            // With --pretty=raw, -z separates commits but does not terminate the last one.
            List<String> raw = result.ok() ? splitRecords(result.output() + '\0') : List.of();
            // A sparse search can reach the limit before every matching commit has been visited.
            if (!result.ok() || raw.size() > GitLog.PAGE) {
                hashes.forEach(hash -> signatures.put(hash, Signature.UNAVAILABLE));
            }
            for (String record : raw) {
                int end = record.indexOf("\n\n");
                if (end < 0 || !record.startsWith("commit ")) {
                    continue;
                }
                String hash = record.substring(7, record.indexOf('\n'));
                String headers = record.substring(0, end);
                boolean signed = headers.contains("\ngpgsig ") || headers.contains("\ngpgsig-sha256 ");
                signatures.put(hash, signed ? Signature.LOCAL_SIGNED : Signature.LOCAL_UNSIGNED);
            }
        } catch (IOException unavailable) {
            hashes.forEach(hash -> signatures.put(hash, Signature.UNAVAILABLE));
        }
        return signatures;
    }

    /**
     * The figures of the clone on its checked-out branch, without the network. {@code partial} gets them as they come:
     * a large history takes seconds to walk. A shallow clone cannot count its history, which stays unread.
     */
    public RepoStats stats(Path repository, Consumer<RepoStats> partial) throws IOException {
        Optional<String> head = commit(repository, "HEAD");
        int[] refs = new int[3];
        for (GitLog.Ref ref : logRefs(repository)) {
            switch (ref.kind()) {
                case LOCAL -> refs[0]++;
                case REMOTE -> refs[1]++;
                default -> refs[2]++;
            }
        }
        boolean shallow = lastLine(run(repository, List.of("rev-parse", "--is-shallow-repository")), "false")
                .equals("true");
        RepoStats stats = new RepoStats(
                true,
                checkedOut(repository),
                head.isEmpty()
                        ? Optional.empty()
                        : seconds(run(repository, List.of("log", "-1", "--no-show-signature", "--format=%at"))),
                RepoStats.History.UNREAD,
                Optional.of(refs[0]),
                Optional.of(refs[1]),
                Optional.of(refs[2]),
                objectsSize(run(repository, List.of("count-objects", "-v"))),
                head.isEmpty(),
                shallow,
                Optional.empty(),
                hashAlgorithm(repository),
                refStorage(repository));
        if (head.isEmpty() || shallow) {
            return stats;
        }
        Counted known = counted.get(repository);
        if (known != null && known.head().equals(head.get())) {
            return stats.withHistory(known.history());
        }
        partial.accept(stats);
        String sha = head.get();
        RepoStats.History history = new RepoStats.History(
                Optional.of(Long.parseLong(lastLine(run(repository, List.of("rev-list", "--count", sha)), "0"))),
                Optional.empty(),
                Optional.empty());
        partial.accept(stats.withHistory(history));
        // Merged histories have a root each: the oldest one is where the repository started
        history = history.withFirst(seconds(
                run(repository, List.of("log", "--max-parents=0", "--no-show-signature", "--format=%at", sha))));
        partial.accept(stats.withHistory(history));
        history = history.withContributors(Optional.of((int) run(repository, List.of("shortlog", "-s", sha)).stream()
                .filter(line -> !line.isBlank())
                .count()));
        counted.put(repository, new Counted(sha, history));
        return stats.withHistory(history);
    }

    private Optional<String> checkedOut(Path repository) {
        try {
            return Optional.of(lastLine(run(repository, List.of("symbolic-ref", "--short", "--quiet", "HEAD")), ""))
                    .filter(name -> !name.isEmpty());
        } catch (IOException detached) {
            // Git fails when HEAD is a commit rather than a branch
            return Optional.empty();
        }
    }

    /** The settings git applies in the clone, from every file it reads, their secrets masked. Read-only. */
    public List<GitSetting> settings(Path repository) throws IOException {
        return GitSetting.parse(
                records(repository, List.of("config", "--list", "--show-scope", "--show-origin", "-z")),
                checkedOut(repository).orElse(""));
    }

    private Optional<RepoStats.HashAlgorithm> hashAlgorithm(Path repository) throws IOException {
        return RepoStats.HashAlgorithm.of(lastLine(run(repository, List.of("rev-parse", "--show-object-format")), ""));
    }

    /** A git older than 2.45 prints the option it does not know back: the setting then says it, unset for files. */
    private Optional<String> refStorage(Path repository) throws IOException {
        String said = lastLine(run(repository, List.of("rev-parse", "--show-ref-format")), "");
        if (said.startsWith("--")) {
            said = config(repository, "extensions.refStorage");
            said = said.isEmpty() ? "files" : said;
        }
        return Optional.of(said).filter(Set.of("files", "reftable")::contains);
    }

    /** The oldest of the dates, one per line, that is a date: some old imports have a commit at the epoch. */
    private static Optional<Instant> seconds(List<String> lines) {
        return lines.stream()
                .filter(line -> !line.isBlank())
                .map(GitLog::instant)
                .filter(at -> at.isAfter(Instant.EPOCH))
                .min(Comparator.naturalOrder());
    }

    /** The loose and packed objects {@code git count-objects -v} counts, in KiB. */
    private static Optional<Long> objectsSize(List<String> lines) {
        long kib = 0;
        for (String line : lines) {
            if (line.startsWith("size: ") || line.startsWith("size-pack: ")) {
                try {
                    kib += Long.parseLong(line.substring(line.indexOf(' ') + 1).strip());
                } catch (NumberFormatException unreadable) {
                    return Optional.empty();
                }
            }
        }
        return Optional.of(kib * 1024);
    }

    /** The commits a shallow clone has without their parents, none in a whole one. */
    private Set<String> shallow(Path repository) throws IOException {
        Path file = repository.resolve(
                lastLine(run(repository, List.of("rev-parse", "--git-path", "shallow")), ".git/shallow"));
        return Files.isRegularFile(file) ? Set.copyOf(Files.readAllLines(file)) : Set.of();
    }

    private List<GitLog.Ref> logRefs(Path repository) throws IOException {
        List<GitLog.Ref> refs = new ArrayList<>();
        for (String line : run(
                repository,
                List.of(
                        "for-each-ref",
                        "--sort=-creatordate",
                        "--format=%(HEAD)%(refname)",
                        "refs/heads",
                        "refs/remotes",
                        "refs/tags"))) {
            if (!line.isBlank()) {
                GitLog.Ref.of(line.substring(1), line.startsWith("*")).ifPresent(refs::add);
            }
        }
        // The sort is stable: each kind stays the newest first
        refs.sort(Comparator.comparing(GitLog.Ref::kind));
        return refs;
    }

    /**
     * What commit {@code sha} changed, as {@link #diff} reads the working tree, a merge against its first parent as
     * GitHub shows it: read-only.
     */
    public List<FileDiff> show(Path repository, String sha) throws IOException {
        if (!SHA.matcher(sha).matches()) {
            throw new IOException("Not a commit: " + sha);
        }
        List<String> arguments = new ArrayList<>(List.of(
                "-c",
                "core.quotePath=false",
                "show",
                "--format=",
                "--first-parent",
                "-m",
                "--submodule=short",
                "--no-color",
                "--no-ext-diff",
                "--no-textconv",
                "--find-renames"));
        arguments.addAll(LocalDiff.PREFIXES);
        arguments.add(sha);
        return LocalDiff.parse(run(repository, arguments));
    }

    /** A full commit hash, SHA-1 or SHA-256: anything else, such as a name starting with "-", never reaches git. */
    private static final Pattern SHA = Pattern.compile("[0-9a-f]{40}|[0-9a-f]{64}");

    private static Optional<String> readable(Path repository, String path) {
        try {
            return Optional.of(CloneFiles.read(repository, path));
        } catch (IOException notText) {
            return Optional.empty();
        }
    }

    /**
     * The conflicting regions of a three-way merge of {@code ours} and {@code theirs} from {@code base}, empty when the
     * merge is clean. The three texts go to a temporary folder that is deleted afterwards: no repository is needed.
     *
     * @throws IOException when git cannot merge them, such as a binary text
     */
    public List<Conflict.Hunk> merge(String ours, String base, String theirs) throws IOException {
        Path folder = Files.createTempDirectory("gh-luna-merge");
        try {
            Path oursFile = Files.writeString(folder.resolve("ours"), ours);
            Path baseFile = Files.writeString(folder.resolve("base"), base);
            Path theirsFile = Files.writeString(folder.resolve("theirs"), theirs);
            List<String> command = List.of(
                    executable,
                    "merge-file",
                    "-p",
                    "--diff3",
                    "-L",
                    "ours",
                    "-L",
                    "base",
                    "-L",
                    "theirs",
                    oursFile.toString(),
                    baseFile.toString(),
                    theirsFile.toString());
            Processes.Result result;
            try {
                result = Processes.run(command, Optional.of(folder), environment, false, TIMEOUT);
            } catch (Processes.TimedOut late) {
                throw new IOException("git merge-file did not finish in time", late);
            }
            // The exit code counts the conflicts; git gives a negative one, read as 255, when it cannot merge
            if (result.exitCode() < 0 || result.exitCode() > 127) {
                throw new IOException("git merge-file cannot merge these files");
            }
            return result.exitCode() == 0 ? List.of() : Conflict.hunks(result.output());
        } finally {
            for (String name : List.of("ours", "base", "theirs")) {
                Files.deleteIfExists(folder.resolve(name));
            }
            Files.deleteIfExists(folder);
        }
    }

    /** The destination must not exist yet. */
    public void clone(String url, Path destination) throws IOException {
        Path parent = destination.toAbsolutePath().getParent();
        // No repository yet: the folder it starts in has no configuration of its own to read
        unguarded(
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
        guard(directory);
        return unguarded(directory, arguments, timeout);
    }

    /** Runs git without the trust check: only where no repository's own configuration applies. */
    private List<String> unguarded(Path directory, List<String> arguments, Duration timeout) throws IOException {
        Processes.Result result = execute(directory, arguments, timeout, true);
        List<String> lines = result.lines();
        if (!result.ok()) {
            throw new IOException(reason(lines, "git " + name(arguments) + " failed"));
        }
        return lines;
    }

    /**
     * Runs a git command given {@code -z}, and returns its output split on NUL: each path as it is, where a line would
     * quote one that holds a quote, a backslash, a tab or a line break. The error output stays out of the records, so
     * a warning cannot glue itself to a path. On a failure the command runs once more to read git's reason.
     */
    private List<String> records(Path directory, List<String> arguments) throws IOException {
        guard(directory);
        Processes.Result result = execute(directory, arguments, TIMEOUT, false);
        if (!result.ok()) {
            run(directory, arguments, TIMEOUT);
            throw new IOException("git " + name(arguments) + " failed");
        }
        return splitRecords(result.output());
    }

    /** The records of {@code -z} output: each one ends with a NUL. */
    static List<String> splitRecords(String output) {
        List<String> records = new ArrayList<>();
        int start = 0;
        for (int end = output.indexOf('\0'); end >= 0; end = output.indexOf('\0', start)) {
            if (end > start) {
                records.add(output.substring(start, end));
            }
            start = end + 1;
        }
        return records;
    }

    private static String name(List<String> arguments) {
        return arguments.stream()
                .filter(argument -> !argument.startsWith("-") && !argument.contains("="))
                .findFirst()
                .orElse("");
    }

    /** Git never prompts, and takes no lock it can do without. */
    private Map<String, String> quiet() {
        Map<String, String> quiet = new HashMap<>(environment);
        quiet.put("GIT_TERMINAL_PROMPT", "0");
        quiet.put("GIT_OPTIONAL_LOCKS", "0");
        return quiet;
    }

    private Processes.Result execute(Path directory, List<String> arguments, Duration timeout, boolean mergeErrors)
            throws IOException {
        List<String> command = new ArrayList<>(arguments.size() + 3);
        command.add(executable);
        // A user's submodule.recurse would have switch, reset, pull or grep run git inside each submodule, under its
        // own configuration, which nobody checked
        command.addAll(List.of("-c", "submodule.recurse=false"));
        command.addAll(arguments);
        Map<String, String> environment = quiet();
        if (timeout.equals(NETWORK_TIMEOUT) && sshUnconfigured(directory)) {
            environment.put("GIT_SSH_COMMAND", "ssh -o BatchMode=yes");
        }
        try {
            return Processes.run(command, Optional.of(directory), environment, mergeErrors, timeout);
        } catch (Processes.TimedOut late) {
            throw new IOException("git " + name(arguments) + " did not finish in time", late);
        }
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

    /**
     * Why git failed: the refused ref of a push, else its last {@code fatal:} or {@code error:} line, without the hints
     * and the advice it prints after them, else its last line. Git only says that it could not read a remote: the line
     * before, from ssh, says why.
     */
    static String reason(List<String> lines, String fallback) {
        List<String> said = lines.stream()
                .map(String::strip)
                .filter(line -> !line.isEmpty() && !line.startsWith("hint:"))
                .toList();
        for (String line : said) {
            if (line.startsWith("! [")) {
                return line.substring(2);
            }
        }
        for (int index = said.size() - 1; index >= 0; index--) {
            String line = said.get(index);
            if (line.startsWith("fatal: Could not read from remote repository") && index > 0) {
                return said.get(index - 1);
            }
            if (line.startsWith("fatal:") || line.startsWith("error:")) {
                return line;
            }
        }
        return lastLine(said, fallback);
    }

    /** The last non-blank line: git puts there what it did. */
    static String lastLine(List<String> lines, String fallback) {
        for (int index = lines.size() - 1; index >= 0; index--) {
            if (!lines.get(index).isBlank()) {
                return lines.get(index).strip();
            }
        }
        return fallback;
    }
}
