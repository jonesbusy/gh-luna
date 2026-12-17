package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ListFilterTest {

    private static final Instant READ = Instant.parse("2026-12-14T09:00:00Z");

    private static WorkItem updated(String when) {
        return new WorkItem(
                WorkItem.Kind.PULL_REQUEST,
                new RepoRef("octocat", "gh-luna"),
                42,
                "Speed up the dashboard",
                "alice",
                WorkItem.State.OPEN,
                false,
                Optional.of("feat/fast"),
                List.of("performance"),
                Instant.parse(when),
                "https://github.com/octocat/gh-luna/pull/42");
    }

    private static final WorkItem RECENT = updated("2026-12-10T09:00:00Z");

    private static WorkItem pinned(WorkItem item) {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                item.repo(),
                item.number(),
                item.title(),
                item.author(),
                item.state(),
                false,
                Optional.empty(),
                item.labels(),
                item.updatedAt(),
                item.url(),
                item.labelColors(),
                true);
    }

    @Test
    void anItemIsStaleWhenNotUpdatedInTheMonthBeforeTheListWasRead() {
        ListFilter filter = ListFilter.initial().readAt(READ);

        assertFalse(filter.stale(updated("2026-11-14T09:00:00Z")));
        assertTrue(filter.stale(updated("2026-11-14T08:59:59Z")));
    }

    @Test
    void staleItemsAreHiddenByDefaultAndShownOnRequest() {
        WorkItem old = updated("2026-10-01T09:00:00Z");
        ListFilter filter = ListFilter.initial().readAt(READ);

        assertFalse(filter.keeps(old));
        assertTrue(filter.keeps(RECENT));
        assertTrue(filter.toggledStale().keeps(old));
    }

    @Test
    void theStaleCountLeavesOutWhatTheKeywordHidesAnyway() {
        List<WorkItem> old = List.of(updated("2026-10-01T09:00:00Z"), updated("2026-09-01T09:00:00Z"));
        ListFilter filter = ListFilter.initial().readAt(READ);

        assertEquals(2, filter.staleHidden(old));
        assertEquals(0, filter.withKeyword("release", false).staleHidden(old));
        assertEquals(0, filter.toggledStale().staleHidden(old), "nothing is hidden when stale items show");
    }

    @Test
    void theKeywordMatchesTitleNumberRepositoryAuthorLabelAndBranchIgnoringCase() {
        ListFilter filter = ListFilter.initial().readAt(READ);

        for (String keyword : List.of("DASHBOARD", "#42", "gh-luna", "alice", "perf", "feat/fast")) {
            assertTrue(filter.withKeyword(keyword, false).keeps(RECENT), keyword);
        }
        assertFalse(filter.withKeyword("release", false).keeps(RECENT));
    }

    @Test
    void aPinnedIssueIsNeverHiddenAsStale() {
        WorkItem old = pinned(updated("2026-10-01T09:00:00Z"));
        ListFilter filter = ListFilter.initial().readAt(READ);

        assertTrue(filter.stale(old));
        assertTrue(filter.keeps(old));
        assertEquals(0, filter.staleHidden(List.of(old)));
    }

    @Test
    void isPinnedKeepsOnlyThePinnedIssues() {
        ListFilter filter = ListFilter.initial().readAt(READ).withKeyword("is:pinned", false);

        assertTrue(filter.keeps(pinned(RECENT)));
        assertFalse(filter.keeps(RECENT));
        assertTrue(ListFilter.QUALIFIERS.contains("is:pinned"));
    }
}
