package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The operations the repository screen offers, worked out from what is known: the clone, its git state and GitHub's
 * answer. Pure, so the rules are tested without git or the network.
 *
 * @param update the Enter action on an existing clone, when a safe one exists
 * @param cloneOffer the c action, present only when there is no clone yet: a clone is never started by Enter
 * @param syncFork the fork sync, present only when GitHub says the repository is a fork
 * @param blocked why there is no {@code update}, in words for the user
 */
public record RepoPlan(
        Optional<Offer> update, Optional<Offer> cloneOffer, Optional<Offer> syncFork, Optional<String> blocked) {

    RepoPlan(Optional<Offer> update, Optional<Offer> syncFork, Optional<String> blocked) {
        this(update, Optional.empty(), syncFork, blocked);
    }

    /**
     * An operation and its description for the confirmation line.
     *
     * @param operation what runs
     * @param text what it will do, in plain words
     */
    public record Offer(RepoOperation operation, String text) {}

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

        if (open.path().isEmpty()) {
            Path destination = open.root().resolve(open.repo().name());
            return new RepoPlan(
                    Optional.empty(),
                    Optional.of(new Offer(
                            RepoOperation.CLONE, "Clone " + open.repo().fullName() + " into " + destination)),
                    sync,
                    Optional.empty());
        }
        if (open.git().isEmpty()) {
            return new RepoPlan(Optional.empty(), sync, Optional.of("Reading the clone"));
        }
        GitStatus git = open.git().get();
        if (!git.clean()) {
            return new RepoPlan(
                    Optional.empty(),
                    sync,
                    Optional.of(changesWords(git) + ": commit, stash or discard them before updating"));
        }
        String defaultBranch = details.map(RepoInfo.Details::defaultBranch).orElse(git.branch());
        if (git.detached() || !defaultBranch.equals(git.branch())) {
            return switchTo(defaultBranch, git, sync, details.isPresent());
        }
        return updateCurrent(defaultBranch, git, sync);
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
                        "Switch from " + from + " to " + defaultBranch + " and update it" + behindWords(git))),
                sync,
                Optional.empty());
    }

    private static RepoPlan updateCurrent(String branch, GitStatus git, Optional<Offer> sync) {
        if (git.upstream().isEmpty()) {
            return new RepoPlan(Optional.empty(), sync, Optional.of(branch + " has no upstream branch to update from"));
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
                    Optional.of(plural(git.ahead(), "commit") + " on " + branch + " not pushed to " + upstream));
        }
        return new RepoPlan(Optional.empty(), sync, Optional.of(branch + " is up to date with " + upstream));
    }

    private static String behindWords(GitStatus git) {
        return git.behind() > 0 ? " with " + plural(git.behind(), "new commit") : "";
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
