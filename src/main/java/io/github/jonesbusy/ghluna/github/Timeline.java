package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.instant;
import static io.github.jonesbusy.ghluna.github.Json.text;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.github.TimelineEvent.Kind;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The events of GitHub's timeline ({@code GET .../issues/{n}/timeline}) worth showing between comments, worded as
 * GitHub words them. Comments, reviews with a text, mentions and subscriptions are left out: the conversation already
 * shows the first two, and the others are noise.
 */
final class Timeline {

    /** Events of one kind by one person this close together are one event, as GitHub groups a label change. */
    static final Duration TOGETHER = Duration.ofMinutes(1);

    private static final int SHORT_SHA = 7;

    private Timeline() {}

    /** One timeline entry before grouping: what it adds to its group, or a whole event for those never grouped. */
    private record Raw(Group group, Instant at, String actor, String item, boolean removed, TimelineEvent event) {}

    /** The events that merge with their neighbours. */
    private enum Group {
        NONE,
        LABEL,
        ASSIGN,
        REVIEW_REQUEST,
        COMMIT
    }

    /** The events of {@code nodes}, GitHub's timeline of an item in {@code repo}, newest first. */
    static List<TimelineEvent> events(JsonNode nodes, String repo) {
        List<Raw> raws = new ArrayList<>();
        nodes.forEach(node -> raw(node, repo).ifPresent(raws::add));
        // GitHub lists commits by their own date, which a rebase may put anywhere: sorted, they sit where they were
        // made
        raws.sort(Comparator.comparing(Raw::at));
        List<TimelineEvent> events = new ArrayList<>();
        int index = 0;
        while (index < raws.size()) {
            Raw first = raws.get(index);
            int end = index + 1;
            while (end < raws.size() && together(first, raws.get(end - 1), raws.get(end))) {
                end++;
            }
            TimelineEvent event = first.group() == Group.NONE ? first.event() : grouped(raws.subList(index, end));
            if (!event.words().isBlank() && !closedByMerge(events, event)) {
                events.add(event);
            }
            index = end;
        }
        return events.reversed();
    }

    private static boolean together(Raw first, Raw previous, Raw next) {
        if (first.group() == Group.NONE || next.group() != first.group()) {
            return false;
        }
        // A push is one run of commits, whoever wrote them and however far apart
        return first.group() == Group.COMMIT
                || (next.actor().equals(first.actor())
                        && !Duration.between(previous.at(), next.at())
                                .minus(TOGETHER)
                                .isPositive());
    }

    /** GitHub closes a pull request as it merges it, and shows the merge alone. */
    private static boolean closedByMerge(List<TimelineEvent> events, TimelineEvent event) {
        if (event.kind() != Kind.CLOSE || events.isEmpty()) {
            return false;
        }
        TimelineEvent last = events.getLast();
        return last.kind() == Kind.MERGE
                && last.actor().equals(event.actor())
                && !Duration.between(last.at(), event.at()).minus(TOGETHER).isPositive();
    }

    private static Optional<Raw> raw(JsonNode node, String repo) {
        String type = text(node, "event");
        Instant at = instant(node, "created_at");
        String actor = login(node.path("actor"));
        return switch (type) {
            case "labeled", "unlabeled" ->
                Optional.of(new Raw(
                        Group.LABEL, at, actor, text(node.path("label"), "name"), type.equals("unlabeled"), null));
            case "assigned", "unassigned" ->
                Optional.of(new Raw(
                        Group.ASSIGN, at, actor, login(node.path("assignee")), type.equals("unassigned"), null));
            case "review_requested", "review_request_removed" ->
                Optional.of(new Raw(
                        Group.REVIEW_REQUEST, at, actor, reviewer(node), type.equals("review_request_removed"), null));
            case "committed" -> {
                Instant made = instant(node.path("committer"), "date");
                String author = text(node.path("author"), "name");
                String item = shortSha(text(node, "sha")) + " " + subject(text(node, "message"));
                yield Optional.of(new Raw(
                        Group.COMMIT,
                        made.equals(Instant.EPOCH) ? instant(node.path("author"), "date") : made,
                        author.isEmpty() ? "someone" : author,
                        item.strip(),
                        false,
                        null));
            }
            case "reviewed" -> reviewed(node);
            default ->
                single(type, node, repo).map(words -> {
                    TimelineEvent event = new TimelineEvent(kind(type), at, actor, words);
                    return new Raw(Group.NONE, at, actor, "", false, event);
                });
        };
    }

    /** A review without a text, which the conversation does not show: an approval or a request for changes. */
    private static Optional<Raw> reviewed(JsonNode node) {
        if (!text(node, "body").isBlank()) {
            return Optional.empty();
        }
        String words = switch (text(node, "state").toUpperCase(Locale.ROOT)) {
            case "APPROVED" -> "approved these changes";
            case "CHANGES_REQUESTED" -> "requested changes";
            case "DISMISSED" -> "reviewed, since dismissed";
            default -> "";
        };
        if (words.isEmpty()) {
            return Optional.empty();
        }
        Instant at = instant(node, "submitted_at");
        String actor = login(node.path("user"));
        return Optional.of(new Raw(Group.NONE, at, actor, "", false, new TimelineEvent(Kind.REVIEW, at, actor, words)));
    }

    /** The words of an event never grouped, or empty for one not shown. */
    private static Optional<String> single(String type, JsonNode node, String repo) {
        String commit = shortSha(text(node, "commit_id"));
        String words = switch (type) {
            case "closed" ->
                "closed this" + closeReason(text(node, "state_reason")) + (commit.isEmpty() ? "" : " in " + commit);
            case "reopened" -> "reopened this";
            case "renamed" ->
                "renamed this from “" + text(node.path("rename"), "from") + "” to “" + text(node.path("rename"), "to")
                        + "”";
            case "referenced" -> commit.isEmpty() ? "" : "referenced this in commit " + commit;
            case "cross-referenced" -> mentioned(node.path("source").path("issue"), repo);
            case "merged" -> "merged this" + (commit.isEmpty() ? "" : " in " + commit);
            case "head_ref_force_pushed" -> "force-pushed the branch";
            case "head_ref_deleted" -> "deleted the branch";
            case "head_ref_restored" -> "restored the branch";
            // REST names neither branch: the head line shows the base the pull request has now
            case "base_ref_changed" -> "changed the base branch";
            case "convert_to_draft" -> "marked this as a draft";
            case "ready_for_review" -> "marked this as ready for review";
            case "milestoned" -> "added this to the " + text(node.path("milestone"), "title") + " milestone";
            case "demilestoned" -> "removed this from the " + text(node.path("milestone"), "title") + " milestone";
            case "locked" -> "locked the conversation";
            case "unlocked" -> "unlocked the conversation";
            case "marked_as_duplicate" -> "marked this as a duplicate";
            case "unmarked_as_duplicate" -> "marked this as not a duplicate";
            case "pinned" -> "pinned this";
            case "unpinned" -> "unpinned this";
            case "transferred" -> "transferred this from another repository";
            default -> "";
        };
        return words.isEmpty() ? Optional.empty() : Optional.of(words);
    }

    private static Kind kind(String type) {
        return switch (type) {
            case "closed" -> Kind.CLOSE;
            case "reopened" -> Kind.REOPEN;
            case "renamed" -> Kind.RENAME;
            case "referenced", "cross-referenced" -> Kind.REFERENCE;
            case "merged" -> Kind.MERGE;
            case "head_ref_force_pushed" -> Kind.FORCE_PUSH;
            default -> Kind.OTHER;
        };
    }

    private static String closeReason(String reason) {
        return switch (reason) {
            case "completed" -> " as completed";
            case "not_planned" -> " as not planned";
            case "duplicate" -> " as a duplicate";
            default -> "";
        };
    }

    /** "mentioned this in #12 Its title", with the repository when it is another one. */
    private static String mentioned(JsonNode issue, String repo) {
        int number = issue.path("number").asInt(0);
        if (number <= 0) {
            return "";
        }
        String other = text(issue.path("repository"), "full_name");
        String where = other.isEmpty() || other.equalsIgnoreCase(repo) ? "" : other;
        String title = text(issue, "title");
        return "mentioned this in " + where + "#" + number + (title.isBlank() ? "" : " " + title.strip());
    }

    private static TimelineEvent grouped(List<Raw> group) {
        Raw first = group.getFirst();
        Raw last = group.getLast();
        List<String> added = items(group, false);
        List<String> removed = items(group, true);
        return switch (first.group()) {
            case LABEL ->
                new TimelineEvent(Kind.LABEL, last.at(), first.actor(), both("labelled", added, "unlabelled", removed));
            case ASSIGN -> {
                boolean self = removed.isEmpty() && added.equals(List.of(first.actor()));
                yield new TimelineEvent(
                        Kind.ASSIGN,
                        last.at(),
                        first.actor(),
                        self ? "self-assigned this" : both("assigned", added, "unassigned", removed));
            }
            case REVIEW_REQUEST ->
                new TimelineEvent(
                        Kind.REVIEW,
                        last.at(),
                        first.actor(),
                        both("requested a review from", added, "removed the review request for", removed));
            case COMMIT ->
                new TimelineEvent(
                        Kind.COMMIT,
                        last.at(),
                        last.actor(),
                        group.size() == 1
                                ? "pushed " + last.item()
                                : "pushed " + group.size() + " commits, the last " + last.item());
            case NONE -> first.event();
        };
    }

    /** The distinct items of the group added, or removed, in order. */
    private static List<String> items(List<Raw> group, boolean removed) {
        return group.stream()
                .filter(raw -> raw.removed() == removed && !raw.item().isEmpty())
                .map(Raw::item)
                .distinct()
                .toList();
    }

    private static String both(String adding, List<String> added, String removing, List<String> removed) {
        List<String> parts = new ArrayList<>();
        if (!added.isEmpty()) {
            parts.add(adding + " " + String.join(", ", added));
        }
        if (!removed.isEmpty()) {
            parts.add(removing + " " + String.join(", ", removed));
        }
        return String.join(" and ", parts);
    }

    private static String reviewer(JsonNode node) {
        String login = text(node.path("requested_reviewer"), "login");
        if (!login.isEmpty()) {
            return login;
        }
        String team = text(node.path("requested_team"), "name");
        return team.isEmpty() ? "" : "team " + team;
    }

    private static String login(JsonNode user) {
        String login = text(user, "login");
        return login.isEmpty() ? "ghost" : login;
    }

    private static String shortSha(String sha) {
        return sha.length() > SHORT_SHA ? sha.substring(0, SHORT_SHA) : sha;
    }

    /** The first line of a commit message. */
    private static String subject(String message) {
        int end = message.indexOf('\n');
        return (end < 0 ? message : message.substring(0, end)).strip();
    }
}
