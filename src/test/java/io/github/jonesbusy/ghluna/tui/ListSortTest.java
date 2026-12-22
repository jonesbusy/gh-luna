package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.jonesbusy.ghluna.github.Family;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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

    /** A pull request with a creation time, a draft state and assignees, for the orders that read them. */
    private static WorkItem item(
            RepoRef repo,
            int number,
            String title,
            String author,
            List<String> labels,
            String updated,
            String created,
            boolean draft,
            List<String> assignees) {
        WorkItem plain = item(repo, number, title, author, labels, updated);
        return new WorkItem(
                plain.kind(),
                repo,
                number,
                title,
                author,
                plain.state(),
                draft,
                plain.branch(),
                labels,
                plain.updatedAt(),
                plain.url(),
                Map.of(),
                false,
                Family.NONE,
                assignees,
                Instant.parse(created));
    }

    // In GitHub's order: most recently updated first. #9 lives in another repository and was opened first
    private static final List<WorkItem> ITEMS = List.of(
            item(LUNA, 5, "beta", "zoe", List.of(), "2026-12-14T00:00:00Z", "2026-12-02T00:00:00Z", true, List.of()),
            item(
                    ALPHA,
                    9,
                    "Alpha",
                    "adam",
                    List.of("ui"),
                    "2026-12-13T00:00:00Z",
                    "2026-12-01T00:00:00Z",
                    false,
                    List.of("zed")),
            item(
                    LUNA,
                    7,
                    "gamma",
                    "Bob",
                    List.of("bug", "ui"),
                    "2026-12-12T00:00:00Z",
                    "2026-12-03T00:00:00Z",
                    false,
                    List.of("Amy", "zed")));

    private static List<Integer> numbers(ListSort sort) {
        return sort.sorted(ITEMS).stream().map(WorkItem::number).toList();
    }

    @Test
    void eachOrderSortsOnItsField() {
        assertEquals(List.of(5, 9, 7), numbers(ListSort.UPDATED));
        assertEquals(List.of(7, 9, 5), numbers(ListSort.STALEST));
        // By when each was opened, not by number: #9 of another repository is the oldest
        assertEquals(List.of(7, 5, 9), numbers(ListSort.NEWEST));
        assertEquals(List.of(9, 5, 7), numbers(ListSort.OLDEST));
        assertEquals(List.of(9, 5, 7), numbers(ListSort.TITLE));
        assertEquals(List.of(9, 7, 5), numbers(ListSort.AUTHOR));
        // Unassigned and unlabelled last
        assertEquals(List.of(7, 9, 5), numbers(ListSort.ASSIGNEE));
        assertEquals(List.of(7, 9, 5), numbers(ListSort.LABELS));
        // The draft last, the ready ones in GitHub's order
        assertEquals(List.of(9, 7, 5), numbers(ListSort.READY));
        assertEquals(List.of(9, 7, 5), numbers(ListSort.REPOSITORY));
    }

    @Test
    void itemsOpenedTogetherAreNewestByNumber() {
        String at = "2026-12-01T00:00:00Z";
        List<WorkItem> same = List.of(
                item(LUNA, 5, "a", "zoe", List.of(), at),
                item(LUNA, 9, "b", "zoe", List.of(), at),
                item(LUNA, 7, "c", "zoe", List.of(), at));
        assertEquals(
                List.of(9, 7, 5),
                ListSort.NEWEST.sorted(same).stream().map(WorkItem::number).toList());
        assertEquals(
                List.of(5, 7, 9),
                ListSort.OLDEST.sorted(same).stream().map(WorkItem::number).toList());
    }

    @Test
    void anItemReadWithoutItsCreationCountsItsLastUpdate() {
        WorkItem item = item(LUNA, 5, "beta", "zoe", List.of(), "2026-12-14T00:00:00Z");
        assertEquals(item.updatedAt(), item.createdAt());
    }

    @Test
    void theRepositoryOrderIsLeftOutInsideOneRepositoryAndReadyWithoutPullRequests() {
        assertEquals(List.of(ListSort.values()), ListSort.choices(true, true));
        assertEquals(
                List.of(
                        ListSort.UPDATED,
                        ListSort.STALEST,
                        ListSort.NEWEST,
                        ListSort.OLDEST,
                        ListSort.TITLE,
                        ListSort.AUTHOR,
                        ListSort.ASSIGNEE,
                        ListSort.LABELS,
                        ListSort.READY),
                ListSort.choices(false, true));
        assertEquals(
                List.of(
                        ListSort.UPDATED,
                        ListSort.STALEST,
                        ListSort.NEWEST,
                        ListSort.OLDEST,
                        ListSort.TITLE,
                        ListSort.AUTHOR,
                        ListSort.ASSIGNEE,
                        ListSort.LABELS),
                ListSort.choices(false, false));
    }

    @Test
    void everyOrderHasItsOwnLabel() {
        assertEquals(
                ListSort.values().length,
                java.util.Arrays.stream(ListSort.values())
                        .map(ListSort::label)
                        .distinct()
                        .count());
    }
}
