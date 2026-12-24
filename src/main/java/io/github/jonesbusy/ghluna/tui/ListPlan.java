package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.RepoCatalog.Entry;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.tui.RepoAction.Change;
import io.github.jonesbusy.ghluna.tui.RepoAction.Target;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What a key of the repository list proposes for the marked repositories, or for the one under the cursor: the change
 * and its targets, or why it is refused before anything is asked. Every rule that keeps a change away from a repository
 * lives here, so the status bar offers a key only where the popup would not refuse it.
 */
final class ListPlan {

    /** The keys of the list that change repositories. */
    enum Key {
        SYNC,
        DELETE,
        ARCHIVE,
        VISIBILITY,
        STAR
    }

    /** A proposal, or a refusal with its reason. */
    sealed interface Plan {

        Change change();

        List<Target> targets();

        record Propose(Change change, List<Target> targets) implements Plan {}

        record Refuse(Change change, List<Target> targets, String reason) implements Plan {}
    }

    private static final int NAMED = 3;

    private ListPlan() {}

    /** Empty when nothing is marked and the cursor is on a group heading. */
    static Optional<Plan> of(PickerState picker, Key key) {
        List<Entry> entries = picker.targets();
        if (entries.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(
                switch (key) {
                    case SYNC -> sync(entries);
                    case DELETE -> delete(picker, entries);
                    case ARCHIVE -> archive(picker, entries);
                    case VISIBILITY -> visibility(picker, entries);
                    case STAR -> star(picker, entries);
                });
    }

    /** The proposal a key would make, for the status bar: empty when the key would be refused. */
    static Optional<Plan.Propose> offer(PickerState picker, Key key) {
        return of(picker, key).filter(Plan.Propose.class::isInstance).map(Plan.Propose.class::cast);
    }

    private static Plan sync(List<Entry> entries) {
        List<Target> targets = targets(entries);
        List<Entry> gone = only(entries, entry -> entry.flags().gone());
        if (!gone.isEmpty()) {
            return new Plan.Refuse(Change.SYNC_FORKS, targets, "GitHub no longer has " + names(gone));
        }
        List<Entry> notForks = only(entries, entry -> !entry.flags().fork());
        if (!notForks.isEmpty()) {
            return new Plan.Refuse(
                    Change.SYNC_FORKS,
                    targets,
                    names(notForks) + (notForks.size() == 1 ? " is" : " are")
                            + " not a fork: only a fork syncs from its upstream");
        }
        return new Plan.Propose(Change.SYNC_FORKS, targets);
    }

    private static Plan delete(PickerState picker, List<Entry> entries) {
        List<Entry> kept =
                only(entries, entry -> entry.flags().gone() && entry.path().isPresent() && !entry.cloneGone());
        if (!kept.isEmpty()) {
            return new Plan.Refuse(
                    Change.DELETE_CLONES,
                    targets(entries),
                    names(kept) + (kept.size() == 1 ? " is gone, but its clone" : " are gone, but their clones")
                            + " also track a repository GitHub did not confirm gone: a clone goes only once every"
                            + " repository its remotes name is gone");
        }
        List<Entry> clones = only(entries, ListPlan::goneClone);
        if (clones.size() == entries.size()) {
            return deleteClones(picker, entries);
        }
        List<Target> targets = targets(entries);
        if (!clones.isEmpty()) {
            return new Plan.Refuse(
                    Change.DELETE_FORKS,
                    targets,
                    "Clones and forks are deleted apart: mark only clones of repositories GitHub no longer has, or"
                            + " only your forks");
        }
        Optional<String> login = picker.login();
        if (login.isEmpty()) {
            return new Plan.Refuse(Change.DELETE_FORKS, targets, "Sign in to delete your forks");
        }
        List<Entry> others = only(entries, entry -> !entry.repo().owner().equalsIgnoreCase(login.get()));
        if (!others.isEmpty()) {
            return new Plan.Refuse(
                    Change.DELETE_FORKS,
                    targets,
                    "Only your own forks can be deleted, and " + names(others) + (others.size() == 1 ? " is" : " are")
                            + " not yours");
        }
        List<Entry> notForks = only(entries, entry -> !entry.flags().fork());
        if (!notForks.isEmpty()) {
            return new Plan.Refuse(
                    Change.DELETE_FORKS,
                    targets,
                    names(notForks) + (notForks.size() == 1 ? " is" : " are")
                            + " not a fork: gh-luna deletes forks only");
        }
        return new Plan.Propose(Change.DELETE_FORKS, targets);
    }

    /**
     * Only a clone strictly inside the scanned folder, and not the one gh-luna runs in, is deleted: the folder itself, a
     * clone found elsewhere, or the clone under the user's feet are refused.
     */
    private static Plan deleteClones(PickerState picker, List<Entry> entries) {
        // A fork and its parent marked together share one clone: it is deleted once
        Set<Path> folders = new HashSet<>();
        List<Target> targets = entries.stream()
                .filter(entry -> folders.add(entry.path().orElseThrow()))
                .map(entry -> new Target(entry.repo(), entry.path()))
                .toList();
        List<Entry> current = only(entries, Entry::current);
        if (!current.isEmpty()) {
            return new Plan.Refuse(
                    Change.DELETE_CLONES,
                    targets,
                    "gh-luna runs in the clone of " + names(current) + ": start it elsewhere to delete that clone");
        }
        Path root = picker.root().toAbsolutePath().normalize();
        List<Entry> outside = only(entries, entry -> {
            Path clone = entry.path().orElseThrow().toAbsolutePath().normalize();
            return !clone.startsWith(root) || clone.equals(root);
        });
        if (!outside.isEmpty()) {
            return new Plan.Refuse(
                    Change.DELETE_CLONES,
                    targets,
                    "The clone of " + names(outside) + " is not inside " + root
                            + ": start gh-luna from the folder that holds it");
        }
        return new Plan.Propose(Change.DELETE_CLONES, targets);
    }

    private static Plan archive(PickerState picker, List<Entry> entries) {
        boolean archived = entries.getFirst().flags().archived();
        Change change = archived ? Change.UNARCHIVE : Change.ARCHIVE;
        Optional<String> refusal = unlisted(picker, entries);
        if (refusal.isEmpty()
                && entries.stream().anyMatch(entry -> entry.flags().archived() != archived)) {
            refusal = Optional.of("Some are archived and some are not: mark only archived ones, or only active ones");
        }
        return plan(change, targets(entries), refusal);
    }

    private static Plan visibility(PickerState picker, List<Entry> entries) {
        boolean hidden = entries.getFirst().flags().privateRepo();
        Change change = hidden ? Change.MAKE_PUBLIC : Change.MAKE_PRIVATE;
        Optional<String> refusal = unlisted(picker, entries);
        if (refusal.isEmpty()
                && entries.stream().anyMatch(entry -> entry.flags().privateRepo() != hidden)) {
            refusal = Optional.of("Some are private and some are public: mark only private ones, or only public ones");
        }
        List<Entry> forks = only(entries, entry -> entry.flags().fork());
        if (refusal.isEmpty() && !forks.isEmpty()) {
            refusal = Optional.of(names(forks) + (forks.size() == 1 ? " is a fork" : " are forks")
                    + ": GitHub keeps the visibility of its network");
        }
        return plan(change, targets(entries), refusal);
    }

    /**
     * Stars the repositories, or unstars them in the starred scope, where GitHub's list says they are starred. Elsewhere
     * gh-luna does not know which are starred, and starring a starred repository changes nothing, so it only stars. A
     * starred scope showing repositories its list does not hold (found by a search) stars those, and refuses a mix.
     */
    private static Plan star(PickerState picker, List<Entry> entries) {
        boolean starredScope = picker.scope() instanceof RepoScope.Starred;
        List<RepoRef> listed = picker.found().map(RepoListing.Found::repos).orElse(List.of());
        boolean unstar = starredScope && listed.contains(entries.getFirst().repo());
        Change change = unstar ? Change.UNSTAR : Change.STAR;
        List<Target> targets = targets(entries);
        if (picker.login().isEmpty()) {
            return new Plan.Refuse(change, targets, "Sign in to star repositories on GitHub");
        }
        List<Entry> gone = only(entries, entry -> entry.flags().gone());
        if (!gone.isEmpty()) {
            return new Plan.Refuse(change, targets, "GitHub no longer has " + names(gone));
        }
        if (starredScope && entries.stream().anyMatch(entry -> listed.contains(entry.repo()) != unstar)) {
            return new Plan.Refuse(
                    change, targets, "Some are starred and some are not: mark only starred ones, or only others");
        }
        return new Plan.Propose(change, targets);
    }

    /**
     * What GitHub's list says decides the direction of a change: a repository it did not list (gone, or a clone outside
     * the scope) is refused rather than guessed.
     */
    private static Optional<String> unlisted(PickerState picker, List<Entry> entries) {
        if (picker.login().isEmpty()) {
            return Optional.of("Sign in to change repositories on GitHub");
        }
        List<RepoRef> listed = picker.found().map(RepoListing.Found::repos).orElse(List.of());
        List<Entry> missing = only(entries, entry -> entry.flags().gone() || !listed.contains(entry.repo()));
        if (missing.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of("GitHub's list does not show " + names(missing) + ": nothing to change");
    }

    private static Plan plan(Change change, List<Target> targets, Optional<String> refusal) {
        return refusal.<Plan>map(reason -> new Plan.Refuse(change, targets, reason))
                .orElseGet(() -> new Plan.Propose(change, targets));
    }

    /** A clone whose remotes name only repositories GitHub answered "not found" for. */
    static boolean goneClone(Entry entry) {
        return entry.cloneGone() && entry.path().isPresent();
    }

    private static List<Target> targets(List<Entry> entries) {
        return entries.stream().map(entry -> Target.of(entry.repo())).toList();
    }

    private static List<Entry> only(List<Entry> entries, Predicate<Entry> test) {
        return entries.stream().filter(test).toList();
    }

    /** The first few full names, then how many more: a refusal stays one line. */
    private static String names(List<Entry> entries) {
        List<String> names =
                entries.stream().map(entry -> entry.repo().fullName()).toList();
        if (names.size() <= NAMED) {
            return String.join(", ", names);
        }
        return String.join(", ", names.subList(0, NAMED)) + " and " + (names.size() - NAMED) + " more";
    }
}
