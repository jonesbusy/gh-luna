package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.OpenPulls;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * A change to repositories of the list, in a popup over it: forking one into the user's account or an organisation,
 * deleting the local clone of a repository GitHub no longer has from its overview, or a {@link Bulk} change on one or
 * several repositories. Each waits for Enter, after a typed confirmation where the change is hard to take back, then
 * shows the outcome.
 */
public sealed interface RepoAction {

    RepoRef repo();

    /** The id of the change while it runs: its answer is taken only under this id. */
    Optional<Long> running();

    /** What GitHub answered, or why the change was refused before it ran. */
    Optional<Note> outcome();

    /** Whether the popup only waits to be closed: the change is done or refused. */
    default boolean finished() {
        return outcome().isPresent() && running().isEmpty();
    }

    /** Forks {@code repo} into one of {@code targets}: the user first, then their organisations. */
    record Fork(RepoRef repo, List<String> targets, int cursor, Optional<Long> running, Optional<Note> outcome)
            implements RepoAction {

        public Fork {
            targets = List.copyOf(targets);
        }

        static Fork choosing(RepoRef repo, String login, List<String> organisations) {
            List<String> targets = new ArrayList<>();
            targets.add(login);
            organisations.stream()
                    .filter(org -> !org.equalsIgnoreCase(login) && !org.equalsIgnoreCase(repo.owner()))
                    .forEach(targets::add);
            return new Fork(repo, targets, 0, Optional.empty(), Optional.empty());
        }

        static Fork refused(RepoRef repo, String reason) {
            return new Fork(repo, List.of(), 0, Optional.empty(), Optional.of(new Note(false, reason)));
        }

        String target() {
            return targets.get(Math.min(cursor, targets.size() - 1));
        }

        /** The user is the first target; the rest are organisations. */
        boolean organisation() {
            return cursor > 0;
        }

        Fork moved(int delta) {
            int last = Math.max(0, targets.size() - 1);
            return new Fork(repo, targets, Math.min(Math.max(cursor + delta, 0), last), running, outcome);
        }

        Fork started(long id) {
            return new Fork(repo, targets, cursor, Optional.of(id), Optional.empty());
        }

        Fork done(Note note) {
            return new Fork(repo, targets, cursor, Optional.empty(), Optional.of(note));
        }
    }

    /**
     * Deletes, from its overview, the local clone of a repository GitHub no longer has, once its full name is typed: it
     * cannot be brought back. Without {@code folder}, it only says why nothing is deleted.
     *
     * @param folder the folder to delete from the disk
     * @param lost what the clone holds that exists nowhere else, in words, for the warning
     */
    record Delete(
            RepoRef repo,
            Optional<Path> folder,
            List<String> lost,
            String typed,
            Optional<Long> running,
            Optional<Note> outcome)
            implements RepoAction {

        public Delete {
            lost = List.copyOf(lost);
        }

        static Delete askingClone(RepoRef repo, Path clone, List<String> lost) {
            return new Delete(repo, Optional.of(clone), lost, "", Optional.empty(), Optional.empty());
        }

        static Delete refused(RepoRef repo, String reason) {
            return new Delete(
                    repo, Optional.empty(), List.of(), "", Optional.empty(), Optional.of(new Note(false, reason)));
        }

        /** Whether the typed name is the repository's: only then does Enter delete it. GitHub names ignore case. */
        boolean confirmed() {
            return typed.strip().equalsIgnoreCase(repo.fullName());
        }

        /** Whether the popup takes typed text: before the delete runs or answers. */
        boolean typing() {
            return running.isEmpty() && outcome.isEmpty();
        }

        Delete withTyped(String value) {
            return new Delete(repo, folder, lost, value, running, outcome);
        }

        Delete started(long id) {
            return new Delete(repo, folder, lost, typed, Optional.of(id), Optional.empty());
        }

        Delete done(Note note) {
            return new Delete(repo, folder, lost, typed, Optional.empty(), Optional.of(note));
        }
    }

    /** What a {@link Bulk} change does to each repository. */
    enum Change {
        SYNC_FORKS("Sync forks", "sync", "fork", "Syncing"),
        DELETE_FORKS("Delete forks", "delete", "fork", "Deleting"),
        DELETE_CLONES("Delete local clones", "delete", "clone", "Deleting"),
        ARCHIVE("Archive", "archive", "repository", "Archiving"),
        UNARCHIVE("Unarchive", "unarchive", "repository", "Unarchiving"),
        MAKE_PUBLIC("Make public", "make", "repository", "Making public"),
        MAKE_PRIVATE("Make private", "make", "repository", "Making private"),
        STAR("Star", "star", "repository", "Starring"),
        UNSTAR("Unstar", "unstar", "repository", "Unstarring");

        private final String title;
        private final String verb;
        private final String noun;
        private final String doing;

        Change(String title, String verb, String noun, String doing) {
            this.title = title;
            this.verb = verb;
            this.noun = noun;
            this.doing = doing;
        }

        /** The popup's title: "Delete fork" for one, "Delete forks" for several. */
        String title(int count) {
            return count == 1 && title.endsWith("s") ? title.substring(0, title.length() - 1) : title;
        }

        /** The key's label in the status bar: "delete fork", "delete 3 forks", "make 2 public". */
        String label(int count) {
            String many = count == 1 ? "" : count + " ";
            return switch (this) {
                case MAKE_PUBLIC -> "make " + many + "public";
                case MAKE_PRIVATE -> "make " + many + "private";
                case ARCHIVE, UNARCHIVE, STAR, UNSTAR -> verb + (count == 1 ? "" : " " + count);
                default -> verb + " " + many + nouns(count);
            };
        }

        /** What Enter does in the popup. */
        String enter() {
            return verb.equals("make") ? "change" : verb;
        }

        String doing() {
            return doing;
        }

        /**
         * Whether Enter alone may start it. A sync, an unarchive and a star change no data and are easy to take back;
         * every other change is confirmed by typing what it does.
         */
        boolean typed() {
            return this != SYNC_FORKS && this != UNARCHIVE && this != STAR && this != UNSTAR;
        }

        String nouns(int count) {
            if (count == 1) {
                return noun;
            }
            return noun.endsWith("y") ? noun.substring(0, noun.length() - 1) + "ies" : noun + "s";
        }

        /** The words typed to confirm a change on several repositories: "delete 3 forks", "make 2 repositories public". */
        String phrase(int count) {
            return switch (this) {
                case MAKE_PUBLIC -> "make " + count + " " + nouns(count) + " public";
                case MAKE_PRIVATE -> "make " + count + " " + nouns(count) + " private";
                default -> verb + " " + count + " " + nouns(count);
            };
        }
    }

    /**
     * One repository of a bulk change.
     *
     * @param folder its clone, the folder deleted by {@link Change#DELETE_CLONES}
     */
    record Target(RepoRef repo, Optional<Path> folder) {

        static Target of(RepoRef repo) {
            return new Target(repo, Optional.empty());
        }
    }

    /**
     * What GitHub answered for a fork before it is deleted: the open pull requests deleting it would close, or why it
     * could not tell.
     */
    record Check(OpenPulls pulls, Optional<String> error) {

        /** Whether deleting the fork is held back: it has open pull requests, or GitHub could not say. */
        boolean blocks() {
            return !pulls.isEmpty() || error.isPresent();
        }
    }

    /** What one repository of a running or finished bulk change came to. */
    record Done(RepoRef repo, Note note) {}

    /**
     * One change on the repositories of {@code targets}: the marked ones of the list, or the one under the cursor. Each
     * is named in the popup. A change that is hard to take back waits until {@link #phrase()} is typed: the full name
     * for one repository, the change and the count for several. A fork deletion first asks GitHub for each fork's open
     * pull requests: a fork with some is skipped, unless Tab includes it.
     *
     * @param checks GitHub's answer per fork, for {@link Change#DELETE_FORKS}
     * @param checking the id of the fork check while it runs
     * @param includeBlocked whether forks with open pull requests, or not checked, are deleted too
     * @param results what each repository came to, in the order the change reached them
     */
    record Bulk(
            Change change,
            List<Target> targets,
            Map<RepoRef, Check> checks,
            Optional<Long> checking,
            boolean includeBlocked,
            String typed,
            List<Done> results,
            Optional<Long> running,
            Optional<Note> outcome)
            implements RepoAction {

        public Bulk {
            targets = List.copyOf(targets);
            checks = Collections.unmodifiableMap(new LinkedHashMap<>(checks));
            results = List.copyOf(results);
        }

        static Bulk asking(Change change, List<Target> targets) {
            return new Bulk(
                    change,
                    targets,
                    Map.of(),
                    Optional.empty(),
                    false,
                    "",
                    List.of(),
                    Optional.empty(),
                    Optional.empty());
        }

        static Bulk refused(Change change, List<Target> targets, String reason) {
            return new Bulk(
                    change,
                    targets,
                    Map.of(),
                    Optional.empty(),
                    false,
                    "",
                    List.of(),
                    Optional.empty(),
                    Optional.of(new Note(false, reason)));
        }

        @Override
        public RepoRef repo() {
            return targets.getFirst().repo();
        }

        /** Whether a fork's open pull requests are still being asked for: nothing starts until every answer is in. */
        boolean waitingForChecks() {
            return change == Change.DELETE_FORKS
                    && outcome.isEmpty()
                    && running.isEmpty()
                    && checks.size() < targets.size();
        }

        boolean blocked(RepoRef repo) {
            return change == Change.DELETE_FORKS
                    && Optional.ofNullable(checks.get(repo)).map(Check::blocks).orElse(true);
        }

        /** How many targets have open pull requests, or could not be checked. */
        long blockedCount() {
            return targets.stream().filter(target -> blocked(target.repo())).count();
        }

        /** The repositories Enter changes: every target, less the blocked forks unless Tab included them. */
        List<Target> chosen() {
            if (includeBlocked) {
                return targets;
            }
            return targets.stream().filter(target -> !blocked(target.repo())).toList();
        }

        /** What must be typed to confirm, case aside: the full name of one repository, or the change and the count. */
        String phrase() {
            List<Target> chosen = chosen();
            return chosen.size() == 1 ? chosen.getFirst().repo().fullName() : change.phrase(chosen.size());
        }

        /** Whether Enter starts the change now. */
        boolean confirmed() {
            if (waitingForChecks() || chosen().isEmpty()) {
                return false;
            }
            return !change.typed() || typed.strip().toLowerCase(Locale.ROOT).equals(phrase().toLowerCase(Locale.ROOT));
        }

        /** Whether the popup takes typed text: before the change runs or answers. */
        boolean typing() {
            return change.typed() && running.isEmpty() && outcome.isEmpty();
        }

        Bulk withTyped(String value) {
            return new Bulk(change, targets, checks, checking, includeBlocked, value, results, running, outcome);
        }

        Bulk checking(long id) {
            return new Bulk(change, targets, checks, Optional.of(id), includeBlocked, typed, results, running, outcome);
        }

        Bulk checked(RepoRef repo, Check check) {
            Map<RepoRef, Check> next = new LinkedHashMap<>(checks);
            next.put(repo, check);
            Optional<Long> still = next.size() < targets.size() ? checking : Optional.empty();
            return new Bulk(change, targets, next, still, includeBlocked, typed, results, running, outcome);
        }

        /** Tab: includes the blocked forks, or leaves them out again. What was typed no longer names the count. */
        Bulk toggledBlocked() {
            return new Bulk(change, targets, checks, checking, !includeBlocked, "", results, running, outcome);
        }

        Bulk started(long id) {
            return new Bulk(
                    change,
                    targets,
                    checks,
                    checking,
                    includeBlocked,
                    typed,
                    List.of(),
                    Optional.of(id),
                    Optional.empty());
        }

        Bulk reached(RepoRef repo, Note note) {
            List<Done> next = new ArrayList<>(results);
            next.add(new Done(repo, note));
            return new Bulk(change, targets, checks, checking, includeBlocked, typed, next, running, outcome);
        }

        Bulk done(Note note) {
            return new Bulk(
                    change,
                    targets,
                    checks,
                    checking,
                    includeBlocked,
                    typed,
                    results,
                    Optional.empty(),
                    Optional.of(note));
        }

        /** What the change came to for {@code repo}, once it was reached. */
        Optional<Note> result(RepoRef repo) {
            return results.stream()
                    .filter(done -> done.repo().equals(repo))
                    .map(Done::note)
                    .findFirst();
        }
    }
}
