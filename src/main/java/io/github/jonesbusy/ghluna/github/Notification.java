package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;

/**
 * One thread of the signed-in user's GitHub inbox: what it is about, why it is there, and whether it was read.
 *
 * @param id GitHub's thread id, which the changes name
 * @param number the pull request or issue number; empty for a release, a discussion, a CI run or an alert
 * @param release GitHub's id of the release a release thread links; empty for any other thread
 * @param reason GitHub's reason, as it sends it: {@code mention}, {@code review_requested}, {@code subscribed}…
 * @param url the page on GitHub, or the closest page GitHub's answer lets us name
 * @param alert the kind of security alert a security thread is about, and the alert when its link names one
 */
public record Notification(
        String id,
        RepoRef repo,
        Subject subject,
        OptionalInt number,
        OptionalLong release,
        String title,
        String reason,
        boolean unread,
        Instant updatedAt,
        String url,
        Optional<AlertLink> alert) {

    /**
     * The security alert a thread is about: its kind, from the thread's type, and its id (a number, or an advisory's
     * GHSA identifier) when the thread's link names one. GitHub often gives a Dependabot thread no link.
     */
    public record AlertLink(SecurityKind kind, Optional<String> id) {}

    /** A thread about no security alert. */
    public Notification(
            String id,
            RepoRef repo,
            Subject subject,
            OptionalInt number,
            OptionalLong release,
            String title,
            String reason,
            boolean unread,
            Instant updatedAt,
            String url) {
        this(id, repo, subject, number, release, title, reason, unread, updatedAt, url, Optional.empty());
    }

    /** What a thread is about. GitHub names more kinds than these; any other is {@link #OTHER}. */
    public enum Subject {
        PULL_REQUEST("pull", "pull request"),
        ISSUE("issue", "issue"),
        RELEASE("release", "release"),
        DISCUSSION("discuss", "discussion"),
        COMMIT("commit", "commit"),
        CHECK_SUITE("ci", "CI run"),
        ALERT("alert", "security alert"),
        OTHER("other", "notification");

        private final String tag;
        private final String noun;

        Subject(String tag, String noun) {
            this.tag = tag;
            this.noun = noun;
        }

        /** The short word a row shows. */
        public String tag() {
            return tag;
        }

        /** What one is called in a sentence. */
        public String noun() {
            return noun;
        }

        /** GitHub's {@code subject.type}. */
        static Subject of(String type) {
            return switch (type) {
                case "PullRequest" -> PULL_REQUEST;
                case "Issue" -> ISSUE;
                case "Release" -> RELEASE;
                case "Discussion" -> DISCUSSION;
                case "Commit" -> COMMIT;
                case "CheckSuite", "WorkflowRun" -> CHECK_SUITE;
                case "RepositoryVulnerabilityAlert",
                        "RepositoryDependabotAlertsThread",
                        "SecurityAdvisory",
                        "RepositoryAdvisory",
                        "CodeScanningAlert",
                        "SecretScanningAlert" -> ALERT;
                default -> OTHER;
            };
        }
    }

    public Notification {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(repo, "repo");
        Objects.requireNonNull(subject, "subject");
        number = number == null ? OptionalInt.empty() : number;
        release = release == null ? OptionalLong.empty() : release;
        title = title == null ? "" : title;
        reason = reason == null ? "" : reason;
        url = url == null ? "" : url;
        alert = alert == null ? Optional.empty() : alert;
    }

    /**
     * Whether gh-luna has a screen for it: a pull request or an issue, by its number, a release on the releases tab, by
     * its id, or a security alert in the repository's security popup.
     */
    public boolean openable() {
        return switch (subject) {
            case PULL_REQUEST, ISSUE -> number.isPresent();
            case DISCUSSION -> true;
            case RELEASE -> release.isPresent();
            case ALERT -> alert.isPresent();
            default -> false;
        };
    }

    /** The reason in a word a row has room for. */
    public String reasonWord() {
        return switch (reason) {
            case "assign" -> "assigned";
            case "author" -> "author";
            case "comment" -> "comment";
            case "ci_activity" -> "ci";
            case "invitation" -> "invited";
            case "manual" -> "subscribed";
            case "mention" -> "mention";
            case "team_mention" -> "team";
            case "review_requested" -> "review";
            case "security_alert" -> "security";
            case "state_change" -> "state";
            case "subscribed" -> "watching";
            case "approval_requested" -> "approval";
            default -> reason.replace('_', ' ');
        };
    }

    /** The reason as a sentence says it: "review requested". */
    public String reasonText() {
        return switch (reason) {
            case "assign" -> "assigned to you";
            case "author" -> "you opened it";
            case "comment" -> "you commented";
            case "ci_activity" -> "CI activity";
            case "invitation" -> "invitation";
            case "manual" -> "you subscribed";
            case "mention" -> "you were mentioned";
            case "team_mention" -> "your team was mentioned";
            case "review_requested" -> "review requested";
            case "security_alert" -> "security alert";
            case "state_change" -> "state changed";
            case "subscribed" -> "watching the repository";
            case "approval_requested" -> "approval requested";
            default -> reason.replace('_', ' ');
        };
    }

    /** The thread once read: it stays in the inbox. */
    public Notification read() {
        return new Notification(id, repo, subject, number, release, title, reason, false, updatedAt, url, alert);
    }
}
