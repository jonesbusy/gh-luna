package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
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
 * @param kind the kind of event, which the feed's {@code type:} filter names
 */
public record FeedEvent(
        String id,
        String actor,
        RepoRef repo,
        String verb,
        Subject subject,
        String title,
        Instant at,
        String url,
        Kind kind) {

    /** The kinds of event GitHub sends, by the word a filter names them with. */
    public enum Kind {
        PUSH("push", "PushEvent"),
        PULL("pr", "PullRequestEvent"),
        REVIEW("review", "PullRequestReviewEvent", "PullRequestReviewCommentEvent"),
        ISSUE("issue", "IssuesEvent"),
        COMMENT("comment", "IssueCommentEvent", "CommitCommentEvent"),
        RELEASE("release", "ReleaseEvent"),
        STAR("star", "WatchEvent"),
        FORK("fork", "ForkEvent"),
        CREATE("create", "CreateEvent"),
        DELETE("delete", "DeleteEvent"),
        WIKI("wiki", "GollumEvent"),
        DISCUSSION("discussion", "DiscussionEvent"),
        MEMBER("member", "MemberEvent"),
        PUBLIC("public", "PublicEvent"),
        /** A type gh-luna does not know: GitHub adds some. */
        OTHER("other");

        private final String word;
        private final List<String> types;

        Kind(String word, String... types) {
            this.word = word;
            this.types = List.of(types);
        }

        public String word() {
            return word;
        }

        /** The kind of GitHub's event {@code type}, such as {@code WatchEvent}. */
        public static Kind of(String type) {
            return Arrays.stream(values())
                    .filter(kind -> kind.types.contains(type))
                    .findFirst()
                    .orElse(OTHER);
        }
    }

    /** An event of a kind not told. */
    public FeedEvent(
            String id, String actor, RepoRef repo, String verb, Subject subject, String title, Instant at, String url) {
        this(id, actor, repo, verb, subject, title, at, url, Kind.OTHER);
    }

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

        record Discussion(int number) implements Subject {}
        /** A page without a numbered subject, such as a wiki. */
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
        kind = kind == null ? Kind.OTHER : kind;
    }

    /** The name a title is known under: {@code owner/name#12} for an issue or a pull request, else empty. */
    public String itemKey() {
        return subject instanceof Subject.Item item ? repo.fullName() + "#" + item.number() : "";
    }
}
