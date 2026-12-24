package io.github.jonesbusy.ghluna.github;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * A stack of pull requests as GitHub has it: its number, its base branch (the trunk), whether it is open, and its pull
 * requests from the bottom, the one closest to the base, to the top. A merged stack stays readable: it is closed and
 * every pull request in it is merged.
 */
public record Stack(int number, String base, boolean open, List<Pull> pulls) {

    /**
     * One pull request of a stack. {@code title}, {@code author} and {@code base} are empty when GitHub's list of stacks
     * gave only the minimal fields; {@code base} is the branch it targets, the head of the one below it, and {@code
     * baseSha} the commit of that branch GitHub recorded when the pull request was last updated.
     */
    public record Pull(
            int number,
            String title,
            String author,
            String head,
            String headSha,
            String base,
            String baseSha,
            WorkItem.State state,
            boolean draft) {

        public Pull {
            title = title == null ? "" : title;
            author = author == null ? "" : author;
            head = head == null ? "" : head;
            headSha = headSha == null ? "" : headSha;
            base = base == null ? "" : base;
            baseSha = baseSha == null ? "" : baseSha;
            Objects.requireNonNull(state, "state");
        }

        public boolean merged() {
            return state == WorkItem.State.MERGED;
        }
    }

    public Stack {
        if (number < 1) {
            throw new IllegalArgumentException("A stack number starts at 1: " + number);
        }
        base = base == null ? "" : base;
        pulls = List.copyOf(pulls);
    }

    public int size() {
        return pulls.size();
    }

    /** The pull requests from the top to the bottom, as {@code gh stack view} and GitHub draw them. */
    public List<Pull> topFirst() {
        return pulls.reversed();
    }

    /** Where {@code pull} stands, 1 for the bottom; empty when it is not in the stack. */
    public Optional<StackPlace> place(int pull) {
        return IntStream.range(0, pulls.size())
                .filter(index -> pulls.get(index).number() == pull)
                .mapToObj(index -> new StackPlace(number, index + 1, pulls.size(), base))
                .findFirst();
    }

    /** The pull request at {@code position}, 1 for the bottom. */
    public Optional<Pull> at(int position) {
        return position >= 1 && position <= pulls.size() ? Optional.of(pulls.get(position - 1)) : Optional.empty();
    }

    /** The pull request just below {@code pull}, toward the base; empty at the bottom or outside the stack. */
    public Optional<Pull> below(int pull) {
        return place(pull).flatMap(place -> at(place.position() - 1));
    }

    /** The pull request just above {@code pull}, away from the base; empty at the top or outside the stack. */
    public Optional<Pull> above(int pull) {
        return place(pull).flatMap(place -> at(place.position() + 1));
    }

    /**
     * The pull requests a merge of {@code pull} takes along, bottom first: every unmerged one from the bottom up to
     * {@code pull} itself. Empty when {@code pull} is not in the stack.
     */
    public List<Pull> mergedWith(int pull) {
        Optional<StackPlace> place = place(pull);
        if (place.isEmpty()) {
            return List.of();
        }
        List<Pull> along = new ArrayList<>();
        for (Pull each : pulls.subList(0, place.get().position())) {
            if (!each.merged()) {
                along.add(each);
            }
        }
        return along;
    }

    /** How many of its pull requests are merged. */
    public int merged() {
        return (int) pulls.stream().filter(Pull::merged).count();
    }

    /** Whether every pull request is merged: the stack is done. */
    public boolean complete() {
        return !pulls.isEmpty() && merged() == pulls.size();
    }

    /**
     * The open pull requests that were last updated on an older head of the one below them, bottom first: GitHub
     * recorded a base commit that is no longer the head below, so they lack its newer commits and the stack needs a
     * rebase. GitHub's API says no more, so the bottom one, against the base branch, is never listed.
     */
    public List<Pull> needsRebase() {
        List<Pull> behind = new ArrayList<>();
        for (int index = 1; index < pulls.size(); index++) {
            Pull below = pulls.get(index - 1);
            Pull pull = pulls.get(index);
            if (pull.state() == WorkItem.State.OPEN
                    && below.state() == WorkItem.State.OPEN
                    && !pull.baseSha().isEmpty()
                    && !below.headSha().isEmpty()
                    && !pull.baseSha().equals(below.headSha())) {
                behind.add(pull);
            }
        }
        return behind;
    }

    /** The top pull request, the last to merge. */
    public Optional<Pull> top() {
        return pulls.isEmpty() ? Optional.empty() : Optional.of(pulls.getLast());
    }
}
