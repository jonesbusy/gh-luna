package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ListSortTest {

    private static final RepoRef LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef ALPHA = new RepoRef("octocat", "alpha");

    static WorkItem item(RepoRef repo, int number, String title, String author, List<String> labels, String updated) {
        return new WorkItem(
                WorkItem.Kind.PULL_REQUEST,
                repo,
                number,
                title,
                author,
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                labels,
                Instant.parse(updated),
                "https://github.com/" + repo.fullName() + "/pull/" + number);
    }

    // In GitHub's order: most recently updated first
    private static final List<WorkItem> ITEMS = List.of(
            item(LUNA, 5, "beta", "zoe", List.of(), "2026-12-14T00:00:00Z"),
            item(ALPHA, 9, "Alpha", "adam", List.of("ui"), "2026-12-13T00:00:00Z"),
            item(LUNA, 7, "gamma", "Bob", List.of("bug", "ui"), "2026-12-12T00:00:00Z"));

    private static List<Integer> numbers(ListSort sort) {
        return sort.sorted(ITEMS).stream().map(WorkItem::number).toList();
    }

    @Test
    void eachOrderSortsOnItsField() {
        assertEquals(List.of(5, 9, 7), numbers(ListSort.UPDATED));
        assertEquals(List.of(7, 9, 5), numbers(ListSort.STALEST));
        assertEquals(List.of(9, 7, 5), numbers(ListSort.NUMBER));
        assertEquals(List.of(9, 5, 7), numbers(ListSort.TITLE));
        assertEquals(List.of(9, 7, 5), numbers(ListSort.AUTHOR));
        assertEquals(List.of(7, 9, 5), numbers(ListSort.LABELS));
        assertEquals(List.of(9, 7, 5), numbers(ListSort.REPOSITORY));
    }

    @Test
    void theRepositoryOrderIsLeftOutInsideOneRepository() {
        assertEquals(List.of(ListSort.values()), ListSort.choices(true));
        assertEquals(
                List.of(
                        ListSort.UPDATED,
                        ListSort.STALEST,
                        ListSort.NUMBER,
                        ListSort.TITLE,
                        ListSort.AUTHOR,
                        ListSort.LABELS),
                ListSort.choices(false));
    }
}
