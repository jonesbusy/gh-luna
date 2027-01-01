package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.git.PullCheckout;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.Tag;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The operations the repository screen offers, worked out from what is known: the clone, its git state and GitHub's
 * answer. Pure, so the rules are tested without git or the network.
 *
 * @param update the u action on an existing clone, when a safe one exists: a pull of the branch checked out, or on a
 *     detached HEAD a switch to the default branch
 * @param cloneOffer the c action, present only when there is no clone yet: so u never starts a clone
 * @param syncFork the fork sync, present only when GitHub says the repository is a fork
 * @param blocked why there is no {@code update}, in words for the user
 * @param settled whether {@code blocked} is good news: the branch is already up to date, so nothing is wrong
 */
public record RepoPlan(
        Optional<Offer> update,
        Optional<Offer> cloneOffer,
        Optional<Offer> syncFork,
        Optional<String> blocked,
        boolean settled) {

    RepoPlan(Optional<Offer> update, Optional<Offer> syncFork, Optional<String> blocked) {
        this(update, Optional.empty(), syncFork, blocked, false);
    }

    /**
     * An operation and its description for the confirmation line.
     *
     * @param operation what runs
     * @param text what it will do, in plain words
     */
    public record Offer(RepoOperation operation, String text) {}

    static Optional<RepoRef> forkParent(AppState.OpenRepo open) {
        return open.info()
                .filter(RepoInfo.Details.class::isInstance)
                .map(RepoInfo.Details.class::cast)
                .filter(details -> details.fork() && details.repo().equals(open.repo()))
                .flatMap(RepoInfo.Details::parent);
    }

    /** Local changes are never touched: the update waits until the clone is clean. */
    public static RepoPlan of(AppState.OpenRepo open) {
        Optional<RepoInfo.Details> details =
                open.info().filter(RepoInfo.Details.class::isInstance).map(RepoInfo.Details.class::cast);
        Optional<Offer> sync = details.filter(RepoInfo.Details::fork)
                .map(fork -> new Offer(
                        RepoOperation.SYNC_FORK,
                        "Update the fork's " + fork.defaultBranch() + " from "
                                + fork.parent().map(RepoRef::fullName).orElse("its upstream")
                                + " on GitHub (the clone is not changed)"));

        if (open.path().isEmpty()
                && open.info().filter(RepoInfo.Gone.class::isInstance).isPresent()) {
            return new RepoPlan(
                    Optional.empty(),
                    sync,
                    Optional.of("GitHub no longer has " + open.repo().fullName() + ": there is nothing to clone"));
        }
        if (open.path().isEmpty()) {
            Path destination = open.root().resolve(open.repo().name());
            return new RepoPlan(
                    Optional.empty(),
                    Optional.of(new Offer(
                            RepoOperation.CLONE, "Clone " + open.repo().fullName() + " into " + destination)),
                    sync,
                    Optional.empty(),
                    false);
        }
        if (open.git().isEmpty()) {
            return new RepoPlan(Optional.empty(), sync, Optional.of("Reading the clone"));
        }
        if (cloneGone(open)) {
            return new RepoPlan(
                    Optional.empty(),
                    sync,
                    Optional.of(
                            "GitHub no longer has " + open.repo().fullName() + ": there is nothing to update from"));
        }
        GitStatus git = open.git().get();
        String defaultBranch = details.map(RepoInfo.Details::defaultBranch).orElse(git.branch());
        if (!git.clean()) {
            String what = git.detached() || defaultBranch.equals(git.branch()) ? "update" : "pull";
            return new RepoPlan(
                    Optional.empty(),
                    sync,
                    Optional.of(changesWords(git)
                            + (git.changed() + git.untracked() == 1
                                    ? ": commit it (C) or stash it (z) to " + what
                                    : ": commit them (C) or stash them (z) to " + what)));
        }
        if (git.detached()) {
            return switchTo(defaultBranch, git, sync, details.isPresent());
        }
        if (git.upstream().isEmpty()
                && untrackingDefault(open).filter(git.branch()::equals).isPresent()) {
            return new RepoPlan(
                    Optional.empty(), sync, Optional.of(git.branch() + " has no branch to pull from: u sets it"));
        }
        // u brings in what was pushed to the branch you are on: U is the one that goes to the default branch
        RepoPlan current = updateCurrent(git.branch(), git, sync);
        if (!defaultBranch.equals(git.branch())) {
            return new RepoPlan(
                    current.update().map(offer -> new Offer(RepoOperation.PULL, offer.text())),
                    Optional.empty(),
                    sync,
                    current.blocked(),
                    current.settled());
        }
        return current;
    }

    /**
     * The rows of the U choice on a branch other than the default one: switch to the default branch and update it
     * first, so U then Enter does what u used to, then update the default branch and stay. Empty on the default branch,
     * where U is u.
     */
    public static List<Offer> defaultBranchChoices(AppState.OpenRepo open) {
        Optional<String> defaultBranch = defaultBranch(open);
        if (open.git().isEmpty() || defaultBranch.isEmpty()) {
            return List.of();
        }
        GitStatus git = open.git().get();
        if (!git.detached() && git.branch().equals(defaultBranch.get())) {
            return List.of();
        }
        String from = git.detached() ? "a detached HEAD" : git.branch();
        return List.of(
                new Offer(
                        RepoOperation.SWITCH_AND_UPDATE,
                        "Switch from " + from + " to " + defaultBranch.get() + " and update it"),
                new Offer(
                        RepoOperation.UPDATE_DEFAULT,
                        "Update " + defaultBranch.get() + " from its upstream and stay on " + from));
    }

    /** Why the switch to the default branch and its update cannot run now: empty when it can. */
    public static Optional<String> switchAndUpdateRefusal(AppState.OpenRepo open) {
        Optional<String> clone = cloneRefusal(open);
        if (clone.isPresent()) {
            return clone;
        }
        if (cloneGone(open)) {
            return Optional.of("GitHub no longer has " + open.repo().fullName() + ": there is nothing to update from");
        }
        GitStatus git = open.git().orElseThrow();
        if (!git.clean()) {
            return Optional.of(changesWords(git)
                    + (git.changed() + git.untracked() == 1
                            ? ": commit it (C) or stash it (z) to switch"
                            : ": commit them (C) or stash them (z) to switch"));
        }
        if (open.info().isEmpty()) {
            return Optional.of("Still asking GitHub for the default branch");
        }
        Optional<String> defaultBranch = defaultBranch(open);
        if (defaultBranch.isEmpty()) {
            return Optional.of("Not on a branch that GitHub knows: sign in to see the default branch");
        }
        return !git.detached() && git.branch().equals(defaultBranch.get())
                ? Optional.of("Already on " + defaultBranch.get() + ": u updates it")
                : Optional.empty();
    }

    /**
     * The {@code *} action on the overview: star the repository, or unstar it when the user starred it. Offered once
     * GitHub said how many stars it has and whether the user is among them: a licence or watch state that GitHub did
     * not give does not hold it back.
     */
    public static Optional<Offer> starOffer(AppState.OpenRepo open) {
        return open.info()
                .filter(RepoInfo.Details.class::isInstance)
                .flatMap(info -> ((RepoInfo.Details) info).stars())
                .map(stars -> stars.starred()
                        ? new Offer(
                                RepoOperation.UNSTAR, "Unstar " + open.repo().fullName() + " on GitHub")
                        : new Offer(RepoOperation.STAR, "Star " + open.repo().fullName() + " on GitHub"));
    }

    /** Why {@code *} does not star or unstar the repository now, in words: empty when it does. */
    public static Optional<String> starRefusal(AppState.OpenRepo open, RepoOperation operation) {
        if (open.info().isEmpty()) {
            return Optional.of("Still asking GitHub about " + open.repo().fullName());
        }
        if (!(open.info().get() instanceof RepoInfo.Details)) {
            return Optional.of("GitHub did not describe " + open.repo().fullName() + ": it cannot be starred");
        }
        Optional<Offer> offer = starOffer(open);
        if (offer.isEmpty()) {
            return Optional.of(
                    ((RepoInfo.Details) open.info().get()).starsRefused()
                            ? "GitHub did not say whether you starred "
                                    + open.repo().fullName() + ": r reads it again"
                            : "Still asking GitHub whether you starred "
                                    + open.repo().fullName());
        }
        if (offer.get().operation() != operation) {
            return Optional.of(
                    operation == RepoOperation.STAR
                            ? "You already starred " + open.repo().fullName()
                            : "You have not starred " + open.repo().fullName());
        }
        return Optional.empty();
    }

    /** What a reset keeps, said under its confirm line: the files it does not touch, and that it cannot be undone. */
    public static final String RESET_KEEPS = "Untracked files stay. Dropped changes cannot be recovered.";

    /**
     * The w action: make the branch match its upstream. Offered only when it would drop something, changes to tracked
     * files or commits not pushed, and the offer says what. Untracked files are kept, so they do not count.
     */
    public static Optional<Offer> reset(AppState.OpenRepo open) {
        if (resetRefusal(open).isPresent()) {
            return Optional.empty();
        }
        GitStatus git = open.git().orElseThrow();
        List<String> lost = new ArrayList<>();
        if (git.changed() > 0) {
            lost.add(plural(git.changed(), "changed file"));
        }
        if (git.ahead() > 0) {
            lost.add(plural(git.ahead(), "unpushed commit"));
        }
        return Optional.of(new Offer(
                RepoOperation.RESET,
                "Reset to " + git.upstream().orElseThrow() + ", dropping " + String.join(" and ", lost)));
    }

    /**
     * Whether n on the overview forks the repository: it belongs to someone else, and there is no clone to open a pull
     * request from, or the clone is on its default branch with no pull request to open. On another branch, n is about
     * that branch.
     */
    public static boolean forkable(AppState.OpenRepo open, Optional<String> login) {
        if (!(open.info().orElse(null) instanceof RepoInfo.Details)
                || login.isEmpty()
                || open.repo().owner().equalsIgnoreCase(login.get())) {
            return false;
        }
        return open.path().isEmpty()
                || onDefaultBranch(open) && pullRefusal(open).isPresent();
    }

    /**
     * Why x on the overview does not delete the fork on GitHub, in words: empty when it does. Only the signed-in user's
     * own fork, as GitHub described it, is offered.
     */
    public static Optional<String> deleteForkRefusal(AppState.OpenRepo open, Optional<String> login) {
        if (open.info().isEmpty()) {
            return Optional.of("Still asking GitHub about " + open.repo().fullName());
        }
        if (!(open.info().get() instanceof RepoInfo.Details details)) {
            return Optional.of("GitHub did not describe " + open.repo().fullName() + ": nothing to delete");
        }
        if (login.isEmpty() || !open.repo().owner().equalsIgnoreCase(login.get())) {
            return Optional.of(
                    "Only your own forks can be deleted, and " + open.repo().fullName() + " is not yours");
        }
        if (!details.fork()) {
            return Optional.of(open.repo().fullName() + " is not a fork: gh-luna deletes forks only");
        }
        return Optional.empty();
    }

    /** Whether GitHub answered that the repository of this clone does not exist: then x deletes the clone. */
    public static boolean cloneGone(AppState.OpenRepo open) {
        return open.path().isPresent()
                && open.info().filter(RepoInfo.Gone.class::isInstance).isPresent();
    }

    /** What GitHub's "not found" means, in words for the user. */
    public static String goneWords(RepoInfo.Gone gone) {
        return "GitHub has no " + gone.repo().fullName() + " any more, or the token cannot see it";
    }

    /** The x action on a clone whose repository is gone, for the overview. Empty otherwise. */
    public static Optional<String> deleteCloneOffer(AppState.OpenRepo open, PickerState picker) {
        if (!cloneGone(open) || deleteCloneRefusal(open, picker).isPresent()) {
            return Optional.empty();
        }
        return Optional.of("Delete the local clone " + open.path().get() + ": GitHub no longer has it");
    }

    /**
     * Why the clone cannot be deleted from here, in words: empty when it can. The clone must sit strictly inside the
     * folder gh-luna scans, so a clone it was started in, or one outside that folder, is never deleted. Every other
     * GitHub repository its remotes name must be gone too, as the latest list found ({@link PickerState#gone()}): a
     * fork's clone is kept while its parent exists.
     */
    public static Optional<String> deleteCloneRefusal(AppState.OpenRepo open, PickerState picker) {
        if (!cloneGone(open)) {
            return Optional.of("Only a clone of a repository GitHub no longer has can be deleted");
        }
        Path clone = open.path().get().toAbsolutePath().normalize();
        Path root = open.root().toAbsolutePath().normalize();
        if (!clone.startsWith(root) || clone.equals(root)) {
            return Optional.of(clone + " is not inside " + root + ": start gh-luna from the folder that holds it");
        }
        if (picker.root().toAbsolutePath().normalize().startsWith(clone)) {
            return Optional.of("gh-luna runs in " + clone + ": start it elsewhere to delete that clone");
        }
        if (open.git().isEmpty()) {
            return Optional.of("Reading the clone");
        }
        List<RepoRef> named = GitHubRemotes.repos(open.git().get().remotes());
        if (!named.contains(open.repo())) {
            return Optional.of("No remote of the clone names " + open.repo().fullName() + " now: it is kept");
        }
        List<RepoRef> others = named.stream()
                .filter(repo -> !repo.equals(open.repo()) && !picker.gone().contains(repo))
                .toList();
        if (!others.isEmpty()) {
            return Optional.of("The clone also tracks "
                    + others.stream().map(RepoRef::fullName).collect(Collectors.joining(", "))
                    + ", which GitHub did not confirm gone: it is kept");
        }
        return Optional.empty();
    }

    /** What the clone holds that exists nowhere else, now that GitHub has no copy: the warning names each. */
    public static List<String> cloneLosses(AppState.OpenRepo open) {
        List<String> lost = new ArrayList<>();
        lost.add("every branch, commit and stash in it");
        open.git().ifPresent(git -> {
            if (git.changed() > 0) {
                lost.add(plural(git.changed(), "changed file") + " not committed");
            }
            if (git.untracked() > 0) {
                lost.add(plural(git.untracked(), "untracked file"));
            }
        });
        lost.add("ignored files, such as build output or local settings");
        return List.copyOf(lost);
    }

    /** Whether w finds nothing to reset because the branch already matches its upstream: good news, not a failure. */
    public static boolean alreadyReset(AppState.OpenRepo open) {
        return cloneRefusal(open).isEmpty()
                && open.git()
                        .filter(git -> !git.detached() && git.upstream().isPresent())
                        .filter(git -> git.changed() == 0 && git.ahead() == 0 && git.behind() == 0)
                        .isPresent();
    }

    /** Why w offers no reset now, in words: empty when it does. */
    public static Optional<String> resetRefusal(AppState.OpenRepo open) {
        Optional<String> clone = cloneRefusal(open);
        if (clone.isPresent()) {
            return clone;
        }
        GitStatus git = open.git().orElseThrow();
        if (git.detached() || git.upstream().isEmpty()) {
            return Optional.of(
                    (git.detached() ? "A detached HEAD" : git.branch()) + " has no upstream branch to reset to");
        }
        if (git.changed() == 0 && git.ahead() == 0) {
            // Behind only, nothing would be dropped: that is an update, not a reset
            return Optional.of(
                    git.behind() > 0
                            ? git.branch() + " is " + plural(git.behind(), "commit") + " behind "
                                    + git.upstream().get() + ": press u to update it"
                            : git.branch() + " already matches "
                                    + git.upstream().get() + ": nothing to reset");
        }
        return Optional.empty();
    }

    /** Why b cannot switch branches now, in words: empty when it can. Local changes are never carried over. */
    public static Optional<String> switchRefusal(AppState.OpenRepo open) {
        Optional<String> clone = cloneRefusal(open);
        if (clone.isPresent()) {
            return clone;
        }
        GitStatus git = open.git().orElseThrow();
        return git.changed() > 0
                ? Optional.of(commitOrStash(git) + " first, or type a new branch name")
                : Optional.empty();
    }

    private static String commitOrStash(GitStatus git) {
        return plural(git.changed(), "changed file") + ": commit (C) or stash " + (git.changed() == 1 ? "it" : "them")
                + " (z)";
    }

    /**
     * Where s checks {@code pull} out: on its own branch when it is open and a remote of the clone is the repository of
     * that branch, a fork's included; otherwise on a branch of its own, fetched from the repository it goes into. Empty
     * when no remote names that repository.
     */
    public static Optional<PullCheckout> checkOut(AppState.OpenRepo open, PullRequest pull) {
        List<GitHubRemotes.Remote> remotes = open.git().map(GitStatus::remotes).orElse(List.of());
        Optional<PullCheckout> branch = pull.headRepo()
                .filter(_ -> pull.state() == WorkItem.State.OPEN)
                .flatMap(head -> remoteOf(remotes, head))
                .map(remote -> new PullCheckout(pull.number(), remote, Optional.of(pull.head())));
        return branch.or(() -> remoteOf(remotes, pull.repo())
                .map(remote -> new PullCheckout(pull.number(), remote, Optional.empty())));
    }

    /**
     * The local branches {@code pull} may be on: the one gh-luna makes for it, then its head branch when the clone has a
     * remote for its repository. Any other fork's {@code main} is not the clone's own.
     */
    static List<String> localBranches(AppState.OpenRepo open, PullRequest pull) {
        List<GitHubRemotes.Remote> remotes = open.git().map(GitStatus::remotes).orElse(List.of());
        List<String> branches = new ArrayList<>();
        branches.add(new PullCheckout(pull.number(), "", Optional.empty()).local());
        pull.headRepo()
                .filter(head ->
                        head.equals(open.repo()) || remoteOf(remotes, head).isPresent())
                .ifPresent(_ -> branches.add(pull.head()));
        return branches;
    }

    /** Why Y cannot list the worktrees over a pull request now, in words: empty when it can. */
    static Optional<String> pullWorktreesRefusal(AppState.OpenRepo open, int number) {
        return open.path().isEmpty()
                ? Optional.of("#" + number + " has no worktree: " + open.repo().fullName() + " is not cloned")
                : cloneRefusal(open);
    }

    private static Optional<String> remoteOf(List<GitHubRemotes.Remote> remotes, RepoRef repo) {
        return GitHubRemotes.remoteFor(remotes, repo);
    }

    /** Why s cannot check the pull request out now, in words: empty when it can. */
    public static Optional<String> checkOutRefusal(AppState.OpenRepo open, PullRequest pull) {
        String name = "#" + pull.number();
        if (open.path().isEmpty()) {
            return Optional.of("Checking out " + name + " needs a clone: press 1, then c to clone "
                    + open.repo().fullName());
        }
        if (open.git().isEmpty()) {
            return Optional.of("Reading the clone");
        }
        GitStatus git = open.git().get();
        if (git.changed() > 0) {
            return Optional.of(commitOrStash(git) + " on the overview (1) first");
        }
        return checkOut(open, pull).isPresent()
                ? Optional.empty()
                : Optional.of(
                        "No remote of the clone is " + pull.repo().fullName() + ": " + name + " cannot be fetched");
    }

    /**
     * Why the clone cannot switch to a branch of {@code repo} now, in words: empty when it can. As for a pull request, a
     * remote of the clone must be that repository, and no tracked file may be changed.
     */
    static Optional<String> switchRefusal(AppState.OpenRepo open, RepoRef repo) {
        if (open.path().isEmpty()) {
            return Optional.of(open.repo().fullName() + " is not cloned: press 1, then c to clone it");
        }
        if (open.git().isEmpty()) {
            return Optional.of("Reading the clone");
        }
        GitStatus git = open.git().get();
        if (branchRemote(open, repo).isEmpty()) {
            return Optional.of("No remote of the clone is " + repo.fullName() + ": add it with E on the overview (1)");
        }
        return git.changed() > 0 ? Optional.of(commitOrStash(git) + " on the overview (1) first") : Optional.empty();
    }

    /** The remote of the clone that is {@code repo}. */
    static Optional<String> branchRemote(AppState.OpenRepo open, RepoRef repo) {
        return remoteOf(open.git().map(GitStatus::remotes).orElse(List.of()), repo);
    }

    /** What happens to the clone once {@code change} created its branch, for the confirmation. */
    static String afterBranch(AppState.OpenRepo open, PullChange.LinkBranch change) {
        return switchRefusal(open, change.target())
                .map(reason -> "The clone does not switch to it. " + reason + ".")
                .orElseGet(() -> {
                    GitStatus git = open.git().orElseThrow();
                    return "Then the clone switches to it from " + (git.detached() ? "a detached commit" : git.branch())
                            + ".";
                });
    }

    /** What s will do, for its confirmation. */
    public static String checkOutWords(AppState.OpenRepo open, PullRequest pull) {
        PullCheckout target = checkOut(open, pull).orElseThrow();
        GitStatus git = open.git().orElseThrow();
        String from = target.remote() + (target.branch().isPresent() ? "" : ", without a branch to push to");
        String to = target.local() + ", #" + pull.number() + " fetched from " + from;
        return git.branch().equals(target.local())
                ? "Update " + to
                : "Switch the clone from " + (git.detached() ? "a detached commit" : git.branch()) + " to " + to;
    }

    /**
     * Why the tag cannot be pushed to {@code remote}: empty when it can. A remote that could not be read does not
     * refuse it, since git never replaces a tag the remote has without force.
     */
    public static Optional<String> tagPushRefusal(Tag tag, String remote) {
        return switch (tag.remote().orElse(Tag.Remote.UNKNOWN)) {
            case PUSHED -> Optional.of(tag.name() + " is already on " + remote);
            case MOVED ->
                Optional.of(remote + " has " + tag.name() + " on another commit: gh-luna never forces a push");
            case MISSING, UNKNOWN -> Optional.empty();
        };
    }

    /** Why the branch picker cannot create a branch now: empty when it can. Changes come along to the new branch. */
    public static Optional<String> createBranchRefusal(AppState.OpenRepo open) {
        return cloneRefusal(open);
    }

    /**
     * Why {@code branch} cannot be marked or deleted: empty when it can. The default branch is never deleted, so GitHub
     * must have named it. The checked-out branch can only go on a remote, which the ways to delete it take care of.
     */
    public static Optional<String> deleteBranchRefusal(AppState.OpenRepo open, GitBranch branch) {
        Optional<String> clone = cloneRefusal(open);
        if (clone.isPresent()) {
            return clone;
        }
        if (open.info().isEmpty()) {
            return Optional.of("Still asking GitHub for the default branch, which is never deleted");
        }
        Optional<String> defaultBranch = defaultBranch(open);
        if (defaultBranch.isEmpty()) {
            return Optional.of("GitHub did not name the default branch, which is never deleted: refresh with r");
        }
        if (branch.name().equals(defaultBranch.get())) {
            return Optional.of(branch.name() + " is the default branch: gh-luna does not delete it");
        }
        if (branch.name().equals(open.git().orElseThrow().branch())
                && branch.remotes().isEmpty()) {
            return Optional.of("You are on " + branch.name() + ": switch to another branch to delete it");
        }
        if (branch.worktree().isPresent() && branch.remotes().isEmpty()) {
            return Optional.of(branch.name() + " is checked out in another worktree: run "
                    + branch.worktreeRemoval().orElseThrow() + " first");
        }
        return Optional.empty();
    }

    /** The repository's default branch, once GitHub has named it. */
    public static Optional<String> defaultBranch(AppState.OpenRepo open) {
        return open.info()
                .filter(RepoInfo.Details.class::isInstance)
                .map(info -> ((RepoInfo.Details) info).defaultBranch())
                .filter(name -> !name.isBlank());
    }

    /**
     * The remote the default branch should pull from: the only one, else the user's fork, else the repository on
     * screen. Empty when the clone has no remote.
     */
    static Optional<String> pullRemote(AppState.OpenRepo open, Optional<String> login) {
        List<GitHubRemotes.Remote> remotes = open.git().map(GitStatus::remotes).orElse(List.of());
        if (remotes.size() == 1) {
            return Optional.of(remotes.getFirst().name());
        }
        List<GitHubRemotes.Match> matches = GitHubRemotes.all(remotes);
        List<GitHubRemotes.Match> own = matches.stream()
                .filter(match ->
                        login.filter(match.repo().owner()::equalsIgnoreCase).isPresent())
                .toList();
        return own.stream()
                .filter(match -> match.repo().equals(open.repo()))
                .findFirst()
                .or(() -> own.stream().findFirst())
                .map(match -> match.remote().name())
                .or(() -> remoteOf(remotes, open.repo()))
                .or(() -> remotes.stream().findFirst().map(GitHubRemotes.Remote::name));
    }

    /** Whether {@link #pullRemote} can tell the fork from its parent: not before GitHub said who is signed in. */
    static boolean pullRemoteKnown(AppState.OpenRepo open, Optional<String> login) {
        return login.isPresent()
                || forkParent(open).isPresent()
                || open.git().filter(git -> git.remotes().size() == 1).isPresent();
    }

    /** The default branch, when the clone has it and its git configuration does not say where it pulls from. */
    private static Optional<String> untrackingDefault(AppState.OpenRepo open) {
        return defaultBranch(open)
                .filter(branch -> open.git()
                        .filter(git ->
                                !git.remotes().isEmpty() && git.untracking().contains(branch))
                        .isPresent());
    }

    /** The repair of a default branch that pulls from nowhere. Changes in the clone do not matter: no file is touched. */
    static Optional<Offer> trackDefault(AppState.OpenRepo open, Optional<String> login) {
        if (open.path().isEmpty() || cloneGone(open)) {
            return Optional.empty();
        }
        return untrackingDefault(open)
                .flatMap(branch -> pullRemote(open, login)
                        .map(remote -> new Offer(
                                RepoOperation.TRACK_DEFAULT,
                                branch + " has no branch to pull from. Make it pull from " + remote + "/" + branch)));
    }

    /** Why U cannot update the default branch now: empty when it can. Changes in the clone do not matter. */
    public static Optional<String> updateDefaultRefusal(AppState.OpenRepo open) {
        Optional<String> clone = cloneRefusal(open);
        if (clone.isPresent()) {
            return clone;
        }
        if (open.info().isEmpty()) {
            return Optional.of("Still asking GitHub for the default branch");
        }
        return defaultBranch(open).isPresent()
                ? Optional.empty()
                : Optional.of("GitHub did not name the default branch: refresh with r");
    }

    /** Why C cannot commit now, in words: empty when it can. */
    public static Optional<String> commitRefusal(AppState.OpenRepo open) {
        Optional<String> clone = cloneRefusal(open);
        if (clone.isPresent()) {
            return clone;
        }
        GitStatus git = open.git().orElseThrow();
        if (git.clean()) {
            return Optional.of("Nothing to commit: the clone has no change");
        }
        if (git.detached()) {
            return Optional.of("Not on a branch: create one with b first");
        }
        return Optional.empty();
    }

    /** Why P cannot push now, in words: empty when it can. A branch behind its upstream is updated first. */
    public static Optional<String> pushRefusal(AppState.OpenRepo open) {
        Optional<String> clone = cloneRefusal(open);
        if (clone.isPresent()) {
            return clone;
        }
        GitStatus git = open.git().orElseThrow();
        if (git.detached()) {
            return Optional.of("Not on a branch: create one with b first");
        }
        if (git.pull().isPresent()) {
            return Optional.of(Git.noPush(git.branch(), git.pull().get()));
        }
        Optional<String> chosen = chosenRemote(open);
        String target = chosen.orElse(pushRemote(open));
        if (git.blocked().contains(target)) {
            return Optional.of(blockedWords(target));
        }
        if (git.upstream().isEmpty()) {
            return Optional.empty();
        }
        if (chosen.isPresent()
                && !git.upstreamRemote().filter(chosen.get()::equals).isPresent()) {
            // Another remote than the upstream's: git tells whether it has the commits
            return Optional.empty();
        }
        if (git.behind() > 0) {
            return Optional.of(git.upstream().get() + " has " + plural(git.behind(), "commit")
                    + " this branch does not: update it first");
        }
        return git.ahead() == 0
                ? Optional.of("Nothing to push: " + git.branch() + " matches "
                        + git.upstream().get())
                : Optional.empty();
    }

    /** What P will do, for its confirmation. */
    public static String pushWords(AppState.OpenRepo open) {
        GitStatus git = open.git().orElseThrow();
        Optional<String> chosen = chosenRemote(open);
        if (chosen.isPresent()) {
            if (git.upstream().isEmpty()) {
                return "Push the new branch " + git.branch() + " to " + chosen.get() + " and track it there";
            }
            if (!git.upstreamRemote().filter(chosen.get()::equals).isPresent()) {
                return "Push " + git.branch() + " to " + chosen.get() + "; it keeps tracking "
                        + git.upstream().get();
            }
        }
        return git.upstream()
                .map(upstream -> "Push " + plural(git.ahead(), "commit") + " on " + git.branch() + " to " + upstream)
                .orElse("Push the new branch " + git.branch() + " to "
                        + open.repo().fullName() + " and track it there");
    }

    /** The refusal of a push, or of a deletion on a remote, to a remote gh-luna blocked. */
    public static String blockedWords(String remote) {
        return remote + " is blocked against pushes: E, then x on it, unblocks it";
    }

    /** The remote picked in the push popup, while its push waits for Enter. */
    public static Optional<String> chosenRemote(AppState.OpenRepo open) {
        return open.work().popup().orElse(null) instanceof RepoPopup.PushTarget target
                        && target.tag().isEmpty()
                ? target.chosen()
                : Optional.empty();
    }

    /**
     * Where P pushes when nothing was picked: the remote of the upstream, else the remote that names the repository,
     * else origin.
     */
    public static String pushRemote(AppState.OpenRepo open) {
        GitStatus git = open.git().orElseThrow();
        return git.upstreamRemote()
                .or(() -> remoteOf(git.remotes(), open.repo()))
                .orElse("origin");
    }

    /** The remote that names the repository on screen, the one never removed from the remotes popup. */
    public static Optional<String> namedRemote(AppState.OpenRepo open) {
        return remoteOf(open.git().map(GitStatus::remotes).orElse(List.of()), open.repo());
    }

    /**
     * The remotes worth adding to the clone: the user's fork of a repository that is not theirs, and the parent of a
     * fork. Each takes the address form the clone's remote already uses, SSH or HTTPS.
     */
    public static List<RepoPopup.RemoteSuggestion> remoteSuggestions(AppState.OpenRepo open, Optional<String> login) {
        List<RepoPopup.RemoteSuggestion> suggestions = new ArrayList<>();
        boolean ssh = open.git().map(GitStatus::remotes).orElse(List.of()).stream()
                .map(GitHubRemotes.Remote::url)
                .anyMatch(url -> url.startsWith("git@") || url.startsWith("ssh://"));
        Optional<RepoInfo.Details> details =
                open.info().filter(RepoInfo.Details.class::isInstance).map(RepoInfo.Details.class::cast);
        details.filter(RepoInfo.Details::fork)
                .flatMap(RepoInfo.Details::parent)
                .ifPresent(parent -> suggestions.add(
                        new RepoPopup.RemoteSuggestion("upstream", address(parent, ssh), "the parent of this fork")));
        login.filter(name -> !name.equalsIgnoreCase(open.repo().owner()))
                .map(name -> new RepoRef(name, open.repo().name()))
                .ifPresent(fork -> suggestions.add(new RepoPopup.RemoteSuggestion(
                        fork.owner().toLowerCase(Locale.ROOT), address(fork, ssh), "your fork, if you have one")));
        return List.copyOf(suggestions);
    }

    private static String address(RepoRef repo, boolean ssh) {
        return ssh ? "git@github.com:" + repo.fullName() + ".git" : "https://github.com/" + repo.fullName() + ".git";
    }

    /**
     * Why n cannot open a pull request now, in words: empty when it can. The branch must be on GitHub with every
     * commit, and must not be the default branch of a repository that is not a fork.
     */
    public static Optional<String> pullRefusal(AppState.OpenRepo open) {
        Optional<String> clone = cloneRefusal(open);
        if (clone.isPresent()) {
            return clone;
        }
        if (!(open.info().orElse(null) instanceof RepoInfo.Details details)) {
            return Optional.of("Still asking GitHub about " + open.repo().fullName());
        }
        GitStatus git = open.git().orElseThrow();
        if (git.detached()) {
            return Optional.of("Not on a branch: create one with b first");
        }
        if (!details.fork() && git.branch().equals(details.defaultBranch())) {
            return Optional.of("On the default branch " + git.branch() + ": create a branch with b first");
        }
        if (git.pull().isPresent()) {
            return Optional.of(git.branch() + " holds #" + git.pull().get() + ", which is already a pull request");
        }
        if (git.upstream().isEmpty()) {
            return Optional.of(git.branch() + " is not on GitHub yet: push it with P first");
        }
        if (git.ahead() > 0) {
            return Optional.of(plural(git.ahead(), "commit") + " not pushed yet: push them with P first");
        }
        return openPull(open)
                .map(pull -> "#" + pull.number() + " is already open from " + git.branch()
                        + ": the pull requests tab has it");
    }

    /** The open pull request of this repository whose head is the branch checked out, as the list read it. */
    public static Optional<WorkItem> openPull(AppState.OpenRepo open) {
        if (open.git().isEmpty() || !(open.work().pulls().items() instanceof Items.Ready ready)) {
            return Optional.empty();
        }
        String branch = open.git().get().branch();
        return ready.items().stream()
                .filter(item -> item.state() == WorkItem.State.OPEN)
                .filter(item -> item.branch().filter(branch::equals).isPresent())
                .findFirst();
    }

    /**
     * The git steps the overview of a clone offers now, for its status bar: commit (of the marked files, or of every
     * change), push and a new pull request.
     */
    public static KeyMap.GitSteps gitSteps(AppState.OpenRepo open, int marked) {
        if (open.path().isEmpty() || open.git().isEmpty()) {
            return KeyMap.GitSteps.NONE;
        }
        return new KeyMap.GitSteps(
                commitRefusal(open).isEmpty(),
                marked,
                pushRefusal(open).isEmpty(),
                // A fork's default branch may go to its parent, but n is offered where work happens: on another branch
                pullRefusal(open).isEmpty() && !onDefaultBranch(open),
                // On the default branch, u updates it and says so
                pullBranch(open).isPresent() && !onDefaultBranch(open));
    }

    /**
     * The u action, and B as its alias: bring the checked-out branch, whichever it is, up to its upstream without a
     * merge commit. Empty, with {@link #pullBranchRefusal} saying why, when there is nothing to pull.
     */
    public static Optional<Offer> pullBranch(AppState.OpenRepo open) {
        if (pullBranchRefusal(open).isPresent()) {
            return Optional.empty();
        }
        GitStatus git = open.git().orElseThrow();
        return updateCurrent(git.branch(), git, Optional.empty())
                .update()
                .map(offer -> new Offer(RepoOperation.PULL, offer.text()));
    }

    /** Why u cannot pull the checked-out branch now, in words: empty when it can. */
    public static Optional<String> pullBranchRefusal(AppState.OpenRepo open) {
        Optional<String> clone = cloneRefusal(open);
        if (clone.isPresent()) {
            return clone;
        }
        if (cloneGone(open)) {
            return Optional.of("GitHub no longer has " + open.repo().fullName() + ": there is nothing to pull from");
        }
        GitStatus git = open.git().orElseThrow();
        if (git.detached()) {
            return Optional.of("Not on a branch: there is nothing to pull");
        }
        if (!git.clean()) {
            return Optional.of(changesWords(git)
                    + (git.changed() + git.untracked() == 1
                            ? ": commit it (C) or stash it (z) to pull"
                            : ": commit them (C) or stash them (z) to pull"));
        }
        RepoPlan plan = updateCurrent(git.branch(), git, Optional.empty());
        return plan.update().isPresent() ? Optional.empty() : plan.blocked();
    }

    /** Whether u has nothing to pull because the branch is already up to date: information, not an error. */
    public static boolean alreadyPulled(AppState.OpenRepo open) {
        return open.git()
                .filter(git -> git.clean() && !git.detached() && git.upstream().isPresent())
                .filter(git -> git.ahead() == 0 && git.behind() == 0)
                .isPresent();
    }

    static boolean onDefaultBranch(AppState.OpenRepo open) {
        return open.info().orElse(null) instanceof RepoInfo.Details details
                && open.git()
                        .map(GitStatus::branch)
                        .filter(details.defaultBranch()::equals)
                        .isPresent();
    }

    static Optional<String> cloneRefusal(AppState.OpenRepo open) {
        if (open.path().isEmpty()) {
            return Optional.of("Not cloned yet: press c to clone it");
        }
        return open.git().isEmpty() ? Optional.of("Reading the clone") : Optional.empty();
    }

    private static RepoPlan switchTo(String defaultBranch, GitStatus git, Optional<Offer> sync, boolean knownDefault) {
        if (!knownDefault) {
            return new RepoPlan(
                    Optional.empty(),
                    sync,
                    Optional.of("Not on a branch that GitHub knows: sign in to see the default branch"));
        }
        String from = git.detached() ? "a detached HEAD" : git.branch();
        return new RepoPlan(
                Optional.of(new Offer(
                        RepoOperation.SWITCH_AND_UPDATE,
                        "Switch from " + from + " to " + defaultBranch + " and update it")),
                sync,
                Optional.empty());
    }

    private static RepoPlan updateCurrent(String branch, GitStatus git, Optional<Offer> sync) {
        if (git.upstream().isEmpty()) {
            return new RepoPlan(
                    Optional.empty(),
                    sync,
                    Optional.of(branch + " has no upstream branch to update from: P pushes it"));
        }
        String upstream = git.upstream().get();
        if (git.ahead() > 0 && git.behind() > 0) {
            return new RepoPlan(
                    Optional.empty(),
                    sync,
                    Optional.of(branch + " has diverged from " + upstream + " (" + git.ahead() + " ahead, "
                            + git.behind() + " behind): resolve it in a terminal"));
        }
        if (git.behind() > 0) {
            return new RepoPlan(
                    Optional.of(new Offer(
                            RepoOperation.UPDATE,
                            "Update " + branch + " with " + plural(git.behind(), "new commit") + " from " + upstream)),
                    sync,
                    Optional.empty());
        }
        if (git.ahead() > 0) {
            return new RepoPlan(
                    Optional.empty(),
                    sync,
                    Optional.of(plural(git.ahead(), "commit") + " on " + branch + " not pushed to " + upstream
                            + ": P pushes " + (git.ahead() == 1 ? "it" : "them")));
        }
        return new RepoPlan(
                Optional.empty(),
                Optional.empty(),
                sync,
                Optional.of(branch + " is up to date with " + upstream),
                true);
    }

    /** "2 changed files, 1 untracked file": only the counts that are not zero. */
    static String changesWords(GitStatus git) {
        List<String> parts = new ArrayList<>();
        if (git.changed() > 0) {
            parts.add(plural(git.changed(), "changed file"));
        }
        if (git.untracked() > 0) {
            parts.add(plural(git.untracked(), "untracked file"));
        }
        return String.join(", ", parts);
    }

    static String plural(int count, String noun) {
        return count + " " + noun + (count == 1 ? "" : "s");
    }
}
