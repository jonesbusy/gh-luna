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
 * issue's parent and sub-issues.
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
        Family family) {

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
    }

    /** The item as a newer read shows it: its title, its draft state and its labels. */
    public WorkItem withShown(String newTitle, boolean newDraft, List<String> newLabels, Map<String, Integer> colors) {
        return new WorkItem(
                kind, repo, number, newTitle, author, state, newDraft, branch, newLabels, updatedAt, url, colors,
                pinned, family);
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
