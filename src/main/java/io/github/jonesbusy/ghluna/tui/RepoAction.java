package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A change to a repository of the list, in a popup over it: forking one into the user's account or an organisation,
 * or deleting one of the user's own forks. Each waits for Enter, then shows what GitHub answered.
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
     * Deletes the user's fork {@code repo}, once its full name is typed: a deleted repository cannot be brought back.
     */
    record Delete(RepoRef repo, String typed, Optional<Long> running, Optional<Note> outcome) implements RepoAction {

        static Delete asking(RepoRef repo) {
            return new Delete(repo, "", Optional.empty(), Optional.empty());
        }

        static Delete refused(RepoRef repo, String reason) {
            return new Delete(repo, "", Optional.empty(), Optional.of(new Note(false, reason)));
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
            return new Delete(repo, value, running, outcome);
        }

        Delete started(long id) {
            return new Delete(repo, typed, Optional.of(id), Optional.empty());
        }

        Delete done(Note note) {
            return new Delete(repo, typed, Optional.empty(), Optional.of(note));
        }
    }
}
