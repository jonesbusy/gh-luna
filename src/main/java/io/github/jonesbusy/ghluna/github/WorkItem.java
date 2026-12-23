package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A pull request or an issue, read from GitHub. Only what the lists and their detail line show. {@code labelColors}
 * holds GitHub's colour of each label, as {@code 0xRRGGBB}; a label without one is left out. {@code pinned} is set on
 * an issue pinned to its repository, at most three of them, which the issues tab lists first. {@code family} is the
 * issue's parent and sub-issues. {@code assignees} are the logins assigned to it, as the list read them.
 * {@code createdAt} is when it was opened; an item made without it, such as one gh-luna just opened, takes its
 * {@code updatedAt}, since nothing is updated before it is created. {@code review} is a pull request's review
 * decision, read apart from the list: {@link ReviewDecision#UNKNOWN} until it is in, and for an issue. {@code checks}
 * is where the checks of a pull request's head commit stand, read with the review decision: empty until it is in, and
 * for an issue; {@link CheckRollup#NONE} when GitHub has none.
 */
public record WorkItem(
        Kind kind,
        RepoRef repo,
        int number,
        String title,
        String author,
        State state,
        boolean draft,
        Optional<String> branch,
        List<String> labels,
        Instant updatedAt,
        String url,
        Map<String, Integer> labelColors,
        boolean pinned,
        Family family,
        List<String> assignees,
        Instant createdAt,
        ReviewDecision review,
        Optional<CheckRollup> checks) {

    public enum Kind {
        PULL_REQUEST,
        ISSUE
    }

    public enum State {
        OPEN,
        CLOSED,
        MERGED
    }

    public WorkItem {
        labels = List.copyOf(labels);
        labelColors = Map.copyOf(labelColors);
        Objects.requireNonNull(family, "family");
        assignees = List.copyOf(assignees);
        createdAt = createdAt == null ? updatedAt : createdAt;
        review = review == null ? ReviewDecision.UNKNOWN : review;
        Objects.requireNonNull(checks, "checks");
    }

    /** An item whose review decision and checks are not read yet. */
    public WorkItem(
            Kind kind,
            RepoRef repo,
            int number,
            String title,
            String author,
            State state,
            boolean draft,
            Optional<String> branch,
            List<String> labels,
            Instant updatedAt,
            String url,
            Map<String, Integer> labelColors,
            boolean pinned,
            Family family,
            List<String> assignees,
            Instant createdAt) {
        this(
                kind,
                repo,
                number,
                title,
                author,
                state,
                draft,
                branch,
                labels,
                updatedAt,
                url,
                labelColors,
                pinned,
                family,
                assignees,
                createdAt,
                ReviewDecision.UNKNOWN,
                Optional.empty());
    }

    /** An item whose creation time was not read: it counts as created when it was last updated. */
    public WorkItem(
            Kind kind,
            RepoRef repo,
            int number,
            String title,
            String author,
            State state,
            boolean draft,
            Optional<String> branch,
            List<String> labels,
            Instant updatedAt,
            String url,
            Map<String, Integer> labelColors,
            boolean pinned,
            Family family,
            List<String> assignees) {
        this(
                kind,
                repo,
                number,
                title,
                author,
                state,
                draft,
                branch,
                labels,
                updatedAt,
                url,
                labelColors,
                pinned,
                family,
                assignees,
                updatedAt);
    }

    /** An item nobody is assigned to. */
    public WorkItem(
            Kind kind,
            RepoRef repo,
            int number,
            String title,
            String author,
            State state,
            boolean draft,
            Optional<String> branch,
            List<String> labels,
            Instant updatedAt,
            String url,
            Map<String, Integer> labelColors,
            boolean pinned,
            Family family) {
        this(
                kind,
                repo,
                number,
                title,
                author,
                state,
                draft,
                branch,
                labels,
                updatedAt,
                url,
                labelColors,
                pinned,
                family,
                List.of());
    }

    /** The item as a newer read shows it: its title, its draft state and its labels. */
    public WorkItem withShown(String newTitle, boolean newDraft, List<String> newLabels, Map<String, Integer> colors) {
        return new WorkItem(
                kind, repo, number, newTitle, author, state, newDraft, branch, newLabels, updatedAt, url, colors,
                pinned, family, assignees, createdAt, review, checks);
    }

    /** The item once it was merged, closed or reopened. */
    public WorkItem withState(State value) {
        return new WorkItem(
                kind,
                repo,
                number,
                title,
                author,
                value,
                draft,
                branch,
                labels,
                updatedAt,
                url,
                labelColors,
                pinned,
                family,
                assignees,
                createdAt,
                review,
                checks);
    }

    /** The item once its assignees changed. */
    public WorkItem withAssignees(List<String> logins) {
        return new WorkItem(
                kind,
                repo,
                number,
                title,
                author,
                state,
                draft,
                branch,
                labels,
                updatedAt,
                url,
                labelColors,
                pinned,
                family,
                logins,
                createdAt,
                review,
                checks);
    }

    /** The pull request with the review decision GitHub gave. */
    public WorkItem withReview(ReviewDecision value) {
        return new WorkItem(
                kind,
                repo,
                number,
                title,
                author,
                state,
                draft,
                branch,
                labels,
                updatedAt,
                url,
                labelColors,
                pinned,
                family,
                assignees,
                createdAt,
                value,
                checks);
    }

    /** The pull request with where GitHub says the checks of its head commit stand. */
    public WorkItem withChecks(CheckRollup value) {
        return new WorkItem(
                kind,
                repo,
                number,
                title,
                author,
                state,
                draft,
                branch,
                labels,
                updatedAt,
                url,
                labelColors,
                pinned,
                family,
                assignees,
                createdAt,
                review,
                Optional.of(value));
    }

    /** Whether {@code login} is among the assignees. GitHub logins ignore case. */
    public boolean assigned(String login) {
        return assignees.stream().anyMatch(login::equalsIgnoreCase);
    }

    /** An item without sub-issues and without a parent. */
    public WorkItem(
            Kind kind,
            RepoRef repo,
            int number,
            String title,
            String author,
            State state,
            boolean draft,
            Optional<String> branch,
            List<String> labels,
            Instant updatedAt,
            String url,
            Map<String, Integer> labelColors,
            boolean pinned) {
        this(
                kind,
                repo,
                number,
                title,
                author,
                state,
                draft,
                branch,
                labels,
                updatedAt,
                url,
                labelColors,
                pinned,
                Family.NONE);
    }

    /** An item that is not pinned. */
    public WorkItem(
            Kind kind,
            RepoRef repo,
            int number,
            String title,
            String author,
            State state,
            boolean draft,
            Optional<String> branch,
            List<String> labels,
            Instant updatedAt,
            String url,
            Map<String, Integer> labelColors) {
        this(kind, repo, number, title, author, state, draft, branch, labels, updatedAt, url, labelColors, false);
    }

    /** An item, not pinned, whose labels come without GitHub's colours. */
    public WorkItem(
            Kind kind,
            RepoRef repo,
            int number,
            String title,
            String author,
            State state,
            boolean draft,
            Optional<String> branch,
            List<String> labels,
            Instant updatedAt,
            String url) {
        this(kind, repo, number, title, author, state, draft, branch, labels, updatedAt, url, Map.of());
    }
}
