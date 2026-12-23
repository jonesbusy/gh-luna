package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.Objects;

/**
 * One event of the activity feed: who did what, where, and when.
 *
 * @param id GitHub's event id
 * @param repo the repository it happened in
 * @param verb what the actor did, as a sentence says it: {@code merged}, {@code requested changes}, {@code pushed}
 * @param subject what it was done to, which Enter opens
 * @param title the subject in words; empty for a pull request, whose event names no title: see {@link FeedClient#titles}
 * @param url the page on GitHub
 */
public record FeedEvent(
        String id, String actor, RepoRef repo, String verb, Subject subject, String title, Instant at, String url) {

    /** What an event is about. */
    public sealed interface Subject {

        /** An issue or a pull request. {@code branch} is the head branch of a pull request, empty when not named. */
        record Item(boolean pull, int number, String branch) implements Subject {}

        record Release(long id) implements Subject {}

        /** Commits, listed from {@code ref}: a branch, or the commit a push ended on, which outlives its branch. */
        record Commits(String ref) implements Subject {}

        /** A branch or a tag that was deleted: there is nothing left to open. */
        record Deleted(String what) implements Subject {}

        /** A repository: the one of the event, or the fork it made. */
        record Repository(RepoRef repo) implements Subject {}

        /** A page gh-luna has no screen for: a discussion or a wiki. */
        record Page() implements Subject {}
    }

    public FeedEvent {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(repo, "repo");
        Objects.requireNonNull(verb, "verb");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(at, "at");
        actor = actor == null ? "" : actor;
        title = title == null ? "" : title;
        url = url == null ? "" : url;
    }

    /** The name a title is known under: {@code owner/name#12} for an issue or a pull request, else empty. */
    public String itemKey() {
        return subject instanceof Subject.Item item ? repo.fullName() + "#" + item.number() : "";
    }
}
