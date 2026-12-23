package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Family;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The keyword of a repository tab as GitHub search terms, and what GitHub found merged into the list's rows. */
class RepoSearchTest {

    private static final RepoRef REPO = new RepoRef("anomalyco", "opencode");
    private static final Instant READ = Instant.parse("2026-12-15T00:00:00Z");

    @Test
    void theKeywordGoesAsTypedInTheRepositoryAndTheKindOfTheTab() {
        assertEquals(
                "repo:anomalyco/opencode is:issue is:open crash -label:bug",
                RepoSearch.terms("crash -label:bug", REPO, false, false));
        assertEquals(
                "repo:anomalyco/opencode is:pr is:draft author:octocat",
                RepoSearch.terms("is:draft author:octocat", REPO, true, true));
    }

    @Test
    void aPhraseKeepsItsQuotesAndABranchIsTheHead() {
        assertEquals(
                "repo:anomalyco/opencode is:pr is:open label:\"good first issue\" head:feat/x",
                RepoSearch.terms("label:\"good first issue\" branch:feat/x", REPO, true, false));
    }

    @Test
    void qualifiersGitHubDoesNotKnowAreLeftOut() {
        assertEquals(
                "repo:anomalyco/opencode is:issue is:open crash milestone:v1",
                RepoSearch.terms(
                        "crash is:stale -is:pinned is:sub-issue is:blocked repo:x is:pr milestone:v1",
                        REPO,
                        false,
                        false));
        assertFalse(RepoSearch.searchable("is:stale -is:pinned"));
        assertFalse(RepoSearch.searchable("label:"));
        assertTrue(RepoSearch.searchable("is:stale crash"));
    }

    private static WorkItem issue(int number, String title, Instant updated, boolean pinned) {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                REPO,
                number,
                title,
                "jdoe",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of(),
                updated,
                "u",
                Map.of(),
                pinned,
                Family.NONE);
    }

    private static List<Integer> numbers(List<WorkItem> items) {
        return items.stream().map(WorkItem::number).toList();
    }

    @Test
    void whatGitHubFoundIsTrustedForItsTermsAndCheckedForGhLunasOwn() {
        WorkItem listed = issue(1, "Crash on start", READ.minusSeconds(60), false);
        // GitHub found it by a word in its description: its title does not say crash
        WorkItem byDescription = issue(2, "Window stays blank", READ.minusSeconds(120), false);
        WorkItem pinned = issue(3, "Known crashes", READ.minusSeconds(180), true);
        ListFilter filter = new ListFilter("crash", false, true, READ);

        assertEquals(List.of(1, 2, 3), numbers(filter.apply(List.of(listed), List.of(byDescription, pinned, listed))));
        assertEquals(
                List.of(3),
                numbers(filter.withKeyword("crash is:pinned", false)
                        .apply(List.of(listed), List.of(byDescription, pinned))));
    }

    @Test
    void aStaleFoundItemIsHiddenAndCountedAsTheListsOwn() {
        WorkItem old = issue(4, "Crash in 2024", READ.minusSeconds(3600L * 24 * 90), false);
        ListFilter filter = new ListFilter("crash", false, true, READ);

        assertEquals(List.of(), filter.apply(List.of(), List.of(old)));
        assertEquals(1, filter.staleHidden(List.of(), List.of(old)));
        assertEquals(List.of(4), numbers(filter.toggledStale().apply(List.of(), List.of(old))));
    }

    @Test
    void aFoundItemTheListHoldsShowsAsTheListHasIt() {
        WorkItem listed = issue(5, "Crash on start", READ.minusSeconds(60), true);
        WorkItem found = issue(5, "Crash on start", READ.minusSeconds(60), false);

        List<WorkItem> rows = new ListFilter("crash", false, true, READ).apply(List.of(listed), List.of(found));

        assertEquals(1, rows.size());
        assertTrue(rows.getFirst().pinned());
    }
}
