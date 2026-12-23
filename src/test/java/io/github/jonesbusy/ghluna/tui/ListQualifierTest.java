package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.jonesbusy.ghluna.github.Family;
import io.github.jonesbusy.ghluna.github.ReviewDecision;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The qualifiers of a pull request or issue filter. */
class ListQualifierTest {

    private static final RepoRef LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef DOTS = new RepoRef("jdoe", "dotfiles");
    private static final Instant READ = Instant.parse("2026-12-15T00:00:00Z");

    private static final WorkItem DRAFT = new WorkItem(
            WorkItem.Kind.PULL_REQUEST,
            LUNA,
            1,
            "Add sorting",
            "octocat",
            WorkItem.State.OPEN,
            true,
            Optional.of("feat/sort"),
            List.of("enhancement", "good first issue"),
            Instant.parse("2026-12-14T00:00:00Z"),
            "u");
    private static final WorkItem MERGED = new WorkItem(
            WorkItem.Kind.PULL_REQUEST,
            DOTS,
            2,
            "Fix login bug",
            "jdoe",
            WorkItem.State.MERGED,
            false,
            Optional.of("fix/login"),
            List.of("bug"),
            Instant.parse("2026-09-01T00:00:00Z"),
            "u");
    private static final WorkItem ISSUE = new WorkItem(
            WorkItem.Kind.ISSUE,
            LUNA,
            3,
            "Login is slow",
            "jdoe",
            WorkItem.State.OPEN,
            false,
            Optional.empty(),
            List.of(),
            Instant.parse("2026-12-10T00:00:00Z"),
            "u");

    @Test
    void subIssuesAndParentsHaveTheirOwnQualifiers() {
        WorkItem parent = family(10, new Family(Optional.empty(), 2, 1));
        WorkItem child = family(11, new Family(Optional.of(new Family.Parent(LUNA, 10)), 0, 0));
        List<WorkItem> items = List.of(parent, child, ISSUE);
        assertEquals(List.of(11), numbers(new ListFilter("is:sub-issue", false, false, READ).apply(items)));
        assertEquals(List.of(10), numbers(new ListFilter("is:parent", false, false, READ).apply(items)));
        assertEquals(List.of(3), numbers(new ListFilter("-is:sub-issue -is:parent", false, false, READ).apply(items)));
    }

    @Test
    void blockedAndBlockingIssuesHaveTheirOwnQualifiers() {
        WorkItem blocked = family(12, new Family(Optional.empty(), 0, 0, 1, 0));
        WorkItem blocking = family(15, new Family(Optional.empty(), 0, 0, 0, 2));
        List<WorkItem> items = List.of(blocked, blocking, ISSUE);
        assertEquals(List.of(12), numbers(new ListFilter("is:blocked", false, false, READ).apply(items)));
        assertEquals(List.of(15), numbers(new ListFilter("is:blocking", false, false, READ).apply(items)));
        assertEquals(List.of(3), numbers(new ListFilter("-is:blocked -is:blocking", false, false, READ).apply(items)));
    }

    @Test
    void reviewNarrowsOnTheDecisionOfAnOpenPullRequest() {
        WorkItem approved = DRAFT.withReview(ReviewDecision.APPROVED);
        WorkItem changes = new WorkItem(
                        WorkItem.Kind.PULL_REQUEST,
                        LUNA,
                        4,
                        "Rework",
                        "octocat",
                        WorkItem.State.OPEN,
                        false,
                        Optional.of("feat/rework"),
                        List.of(),
                        Instant.parse("2026-12-14T00:00:00Z"),
                        "u")
                .withReview(ReviewDecision.CHANGES_REQUESTED);
        WorkItem waiting = changes.withReview(ReviewDecision.REQUIRED);
        WorkItem free = changes.withReview(ReviewDecision.NONE);
        WorkItem unread = changes;
        WorkItem mergedApproved = MERGED.withReview(ReviewDecision.APPROVED);
        List<WorkItem> items = List.of(approved, changes, mergedApproved, ISSUE);
        assertEquals(List.of(1), numbers(new ListFilter("review:approved", false, false, READ).apply(items)));
        assertEquals(List.of(4), numbers(new ListFilter("review:changes_requested", false, false, READ).apply(items)));
        assertEquals(
                List.of(2, 3),
                numbers(new ListFilter("-review:approved -review:changes_requested", false, false, READ).apply(items)));
        assertEquals(
                List.of(4),
                numbers(new ListFilter("review:required", false, false, READ).apply(List.of(waiting, approved))));
        assertEquals(
                List.of(4), numbers(new ListFilter("review:none", false, false, READ).apply(List.of(free, approved))));
        assertEquals(
                List.of(),
                numbers(new ListFilter("review:none", false, false, READ).apply(List.of(unread))),
                "a decision not read yet is not \"none\"");
    }

    private static WorkItem family(int number, Family family) {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                LUNA,
                number,
                "Roadmap",
                "jdoe",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of(),
                Instant.parse("2026-12-10T00:00:00Z"),
                "u",
                Map.of(),
                false,
                family);
    }

    private static List<Integer> numbers(List<WorkItem> items) {
        return items.stream().map(WorkItem::number).toList();
    }

    private static List<Integer> kept(String keyword) {
        ListFilter filter = new ListFilter(keyword, false, false, READ);
        return filter.apply(List.of(DRAFT, MERGED, ISSUE)).stream()
                .map(WorkItem::number)
                .toList();
    }

    @Test
    void everyWordMustMatchSomewhere() {
        assertEquals(List.of(2, 3), kept("login"));
        assertEquals(List.of(2), kept("login fix"));
        assertEquals(List.of(), kept("\"login fix\""));
        assertEquals(List.of(3), kept("#3"));
    }

    @Test
    void qualifiersNarrowOnOneField() {
        assertEquals(List.of(2), kept("label:bug"));
        assertEquals(List.of(1), kept("label:\"good first issue\""));
        assertEquals(List.of(2, 3), kept("author:jdoe"));
        assertEquals(List.of(1, 3), kept("repo:gh-luna"));
        assertEquals(List.of(1), kept("branch:feat"));
        assertEquals(List.of(3), kept("no:label"));
    }

    @Test
    void isNamesAKindAStateOrStaleness() {
        assertEquals(List.of(1, 2), kept("is:pr"));
        assertEquals(List.of(3), kept("is:issue"));
        assertEquals(List.of(1, 3), kept("is:open"));
        assertEquals(List.of(2), kept("is:closed"));
        assertEquals(List.of(2), kept("is:merged"));
        assertEquals(List.of(1), kept("is:draft"));
        assertEquals(List.of(2), kept("is:stale"));
    }

    @Test
    void aMinusExcludes() {
        assertEquals(List.of(2, 3), kept("-is:draft"));
        assertEquals(List.of(1, 3), kept("-label:bug"));
        assertEquals(List.of(1), kept("-login"));
    }

    @Test
    void anUnknownQualifierIsMatchedAsText() {
        assertEquals(List.of(), kept("milestone:v1"));
        assertEquals(List.of(), kept("is:unknown"));
    }

    @Test
    void aLabelOrAnAuthorMatchesAWholeNameAsOnGitHub() {
        assertEquals(List.of(), kept("label:\"good first\""));
        assertEquals(List.of(), kept("label:bu"));
        assertEquals(List.of(2), kept("label:BUG"));
        assertEquals(List.of(), kept("author:jd"));
        assertEquals(List.of(1, 3), kept("-author:jdo -is:merged"));
    }
}
