package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkClient;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/**
 * A repository with more issues than one read holds: the list grows at its end as the cursor nears it, a refresh keeps
 * what was read, and the tab counts every issue GitHub has.
 */
class LargeListTest {

    private static final int FIRST = 300;

    /**
     * Issues numbered down from {@code first} plus 10000, the most recently updated first, all within the last month:
     * none is the fixture's #7, which the cursor would follow.
     */
    private static List<WorkItem> issues(int first, int count) {
        List<WorkItem> items = new ArrayList<>();
        for (int number = 10_000 + first; number > 10_000 + first - count; number--) {
            items.add(new WorkItem(
                    WorkItem.Kind.ISSUE,
                    PullFixtures.GH_LUNA,
                    number,
                    "Issue " + number,
                    "bob",
                    WorkItem.State.OPEN,
                    false,
                    Optional.empty(),
                    List.of(),
                    TestClock.NOW.minusSeconds(60L * (10_000 + FIRST - number + 1)),
                    "https://github.com/octocat/gh-luna/issues/" + number));
        }
        return items;
    }

    /** On the issues tab, with the first {@link #FIRST} of 3047 open issues read and more on GitHub. */
    private static AppModel onALargeIssueList() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        long lists = model.state().open().listsId();
        model.onIssues(
                lists,
                new Items.Ready(
                        issues(FIRST, FIRST),
                        Optional.empty(),
                        true,
                        WorkClient.FIRST_PAGES,
                        false,
                        OptionalInt.of(3047)));
        model.update(Command.TAB_ISSUES);
        return model;
    }

    private static String screen(AppModel model) {
        return Frames.toPlainText(Frames.render(
                new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 120, 40), 120, 40));
    }

    private static Pane issuePane(AppModel model) {
        return model.state().open().work().issues();
    }

    @Test
    void theTopOfTheListReadsNothingMore() {
        AppModel model = onALargeIssueList();
        assertSame(Effect.NONE, model.update(Command.MOVE_DOWN));
    }

    @Test
    void nearingTheEndReadsTheNextPagesOnce() {
        AppModel model = onALargeIssueList();
        model.update(Command.END);
        Pane pane = issuePane(model);
        assertTrue(pane.growing().isPresent(), "the next pages are on their way");

        // Moving again while they are read asks nothing more
        assertSame(Effect.NONE, model.update(Command.MOVE_UP));
    }

    @Test
    void theNextPagesStartAfterTheOnesListed() {
        AppModel model = onALargeIssueList();
        Effect.LoadMoreWork more = assertInstanceOf(Effect.LoadMoreWork.class, model.update(Command.END));
        assertFalse(more.pullRequests());
        assertFalse(more.closed());
        assertEquals(WorkClient.FIRST_PAGES, more.after());
        assertEquals(model.state().open().listsId(), more.listsId());
    }

    @Test
    void theOlderIssuesAreAddedAtTheEndAndTheCursorStays() {
        AppModel model = onALargeIssueList();
        Effect.LoadMoreWork more = assertInstanceOf(Effect.LoadMoreWork.class, model.update(Command.END));
        WorkItem selected = issuePane(model).selected().orElseThrow();

        // The first issue of the next pages was updated meanwhile and is already listed: it is not listed twice
        List<WorkItem> older = new ArrayList<>(issues(FIRST, 1));
        older.addAll(olderIssues());
        model.onMoreWork(
                more.requestId(),
                more.listsId(),
                false,
                new Items.Ready(
                        older,
                        Optional.empty(),
                        true,
                        WorkClient.FIRST_PAGES + WorkClient.MORE_PAGES,
                        false,
                        OptionalInt.empty()));

        Pane pane = issuePane(model);
        Items.Ready ready = (Items.Ready) pane.items();
        assertEquals(FIRST + 50, ready.items().size());
        assertEquals(WorkClient.FIRST_PAGES + WorkClient.MORE_PAGES, ready.pages());
        assertEquals(OptionalInt.of(3047), ready.total(), "GitHub's count stays");
        assertEquals(selected, pane.selected().orElseThrow());
        assertTrue(pane.growing().isEmpty());
    }

    /** Fifty issues older than the first ones read. */
    private static List<WorkItem> olderIssues() {
        return issues(-1000, 50);
    }

    @Test
    void pagesForAnEarlierReadOfTheListsAreDropped() {
        AppModel model = onALargeIssueList();
        Effect.LoadMoreWork more = assertInstanceOf(Effect.LoadMoreWork.class, model.update(Command.END));
        // c lists closed issues too: the pages asked continue the open list, not this one
        model.update(Command.CHANGE_SCOPE);

        model.onMoreWork(more.requestId(), more.listsId(), false, new Items.Ready(olderIssues()));

        assertEquals(FIRST, issuePane(model).allRows().size());
        assertTrue(issuePane(model).growing().isEmpty(), "the wait ends: the end of the list may ask again");
    }

    @Test
    void aFailureLeavesTheListAndSaysWhy() {
        AppModel model = onALargeIssueList();
        Effect.LoadMoreWork more = assertInstanceOf(Effect.LoadMoreWork.class, model.update(Command.END));

        model.onMoreWork(more.requestId(), more.listsId(), false, new Items.Failed("Server Error"));

        assertEquals(FIRST, issuePane(model).allRows().size());
        assertTrue(
                model.state().open().note().orElseThrow().text().contains("Server Error"),
                model.state().open().note().toString());
        // The next move near the end asks again
        assertInstanceOf(Effect.LoadMoreWork.class, model.update(Command.MOVE_UP));
    }

    @Test
    void nothingMoreIsReadWhileTheListIsStillArriving() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_ISSUES);
        Effect refresh = model.update(Command.REFRESH);
        long lists = model.state().open().listsId();
        assertTrue(refresh instanceof Effect.Batch);
        model.onIssues(
                lists, new Items.Ready(issues(FIRST, 100), Optional.empty(), true, 1, true, OptionalInt.of(3047)));

        assertSame(Effect.NONE, model.update(Command.END));
    }

    @Test
    void theIssuesGrowWhileThePullRequestsAreStillRead() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_ISSUES);
        model.update(Command.REFRESH);
        model.onIssues(
                model.state().open().listsId(),
                new Items.Ready(
                        issues(FIRST, FIRST),
                        Optional.empty(),
                        true,
                        WorkClient.FIRST_PAGES,
                        false,
                        OptionalInt.of(3047)));

        assertInstanceOf(Effect.LoadMoreWork.class, model.update(Command.END));
    }

    @Test
    void aListThatHoldsEveryIssueReadsNothingMore() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onIssues(model.state().open().listsId(), new Items.Ready(issues(FIRST, FIRST)));
        model.update(Command.TAB_ISSUES);

        assertSame(Effect.NONE, model.update(Command.END));
    }

    @Test
    void aFilterThatKeepsFewIssuesReadsFurtherBackAsTheCursorMoves() {
        AppModel model = onALargeIssueList();
        model.update(Command.START_FILTER);
        "Issue 29".chars().forEach(c -> model.update(new Action.Type(c)));

        assertInstanceOf(Effect.LoadMoreWork.class, model.update(Command.MOVE_DOWN));
    }

    @Test
    void aRefreshReadsAsManyPagesAsTheListHolds() {
        AppModel model = onALargeIssueList();
        Effect.LoadMoreWork more = assertInstanceOf(Effect.LoadMoreWork.class, model.update(Command.END));
        model.onMoreWork(
                more.requestId(),
                more.listsId(),
                false,
                new Items.Ready(olderIssues(), Optional.empty(), true, 15, false, OptionalInt.empty()));

        Effect refresh = model.update(Command.REFRESH);

        Effect.LoadWork load = ((Effect.Batch) refresh)
                .effects().stream()
                        .filter(Effect.LoadWork.class::isInstance)
                        .map(Effect.LoadWork.class::cast)
                        .findFirst()
                        .orElseThrow();
        assertEquals(15, load.issuePages());
        assertEquals(WorkClient.FIRST_PAGES, load.pullPages());
    }

    @Test
    void listingClosedIssuesStartsFromTheFirstPages() {
        AppModel model = onALargeIssueList();
        Effect.LoadMoreWork more = assertInstanceOf(Effect.LoadMoreWork.class, model.update(Command.END));
        model.onMoreWork(
                more.requestId(),
                more.listsId(),
                false,
                new Items.Ready(olderIssues(), Optional.empty(), true, 15, false, OptionalInt.empty()));

        Effect.LoadWork load = assertInstanceOf(Effect.LoadWork.class, model.update(Command.CHANGE_SCOPE));

        assertEquals(WorkClient.FIRST_PAGES, load.issuePages());
    }

    @Test
    void listingClosedIssuesShowsTheirPagesAsTheyArriveAndAddsNoOpenOnesMeanwhile() {
        AppModel model = onALargeIssueList();

        Effect.LoadWork load = assertInstanceOf(Effect.LoadWork.class, model.update(Command.CHANGE_SCOPE));

        assertFalse(load.fresh(), "nothing changed on GitHub: the saved copy and the first page show at once");
        // The open issues stay on screen until the closed ones arrive; older pages of another list must not join them
        assertSame(Effect.NONE, model.update(Command.END));
        model.onIssues(
                load.requestId(),
                new Items.Ready(issues(FIRST, 100), Optional.empty(), true, 1, true, OptionalInt.of(9000)));
        assertSame(Effect.NONE, model.update(Command.MOVE_UP), "the first pages are still arriving");
        model.onIssues(
                load.requestId(),
                new Items.Ready(
                        issues(FIRST, FIRST),
                        Optional.empty(),
                        true,
                        WorkClient.FIRST_PAGES,
                        false,
                        OptionalInt.of(9000)));
        Effect.LoadMoreWork more = assertInstanceOf(Effect.LoadMoreWork.class, model.update(Command.END));
        assertTrue(more.closed());
    }

    @Test
    void aRefreshGitHubCannotAnswerKeepsTheListAndSaysWhy() {
        AppModel model = onALargeIssueList();
        model.update(Command.REFRESH);

        model.onIssues(model.state().open().listsId(), new Items.Failed("Bad credentials"));

        Items.Ready ready = assertInstanceOf(Items.Ready.class, issuePane(model).items());
        assertEquals(FIRST, ready.items().size(), "a refresh never blanks the list");
        assertEquals(Optional.of("Cannot refresh: Bad credentials"), ready.notice());
        assertInstanceOf(Effect.LoadMoreWork.class, model.update(Command.END), "the list can still grow");
    }

    @Test
    void theTabCountsEveryIssueAndTheListSaysHowFarItReaches() {
        AppModel model = onALargeIssueList();
        String screen = screen(model);
        assertTrue(screen.contains("Issues 3047"), screen);
        assertTrue(screen.contains("300 of 3047"), screen);
    }

    @Test
    void theEndOfTheListSaysOlderIssuesAreRead() {
        AppModel model = onALargeIssueList();
        model.update(Command.END);
        String screen = screen(model);
        assertTrue(screen.contains("Reading older issues"), screen);
    }

    @Test
    void nothingMatchingSaysHowFarBackTheFilterLooked() {
        AppModel model = onALargeIssueList();
        model.update(Command.START_FILTER);
        "nowhere".chars().forEach(c -> model.update(new Action.Type(c)));
        String screen = screen(model);
        assertTrue(screen.contains("Nothing matches \"nowhere\" in the 300 newest."), screen);
        assertTrue(screen.contains("↓ reads older issues"), screen);
    }

    @Test
    void aClickNearTheEndReadsTheNextPagesToo() {
        AppModel model = onALargeIssueList();
        int last = issuePane(model).rows().size() - 1;

        Effect opened = model.update(new Action.Pick(Optional.empty(), last));

        assertFalse(Effects.find(opened, Effect.LoadMoreWork.class).pullRequests());
        Effects.find(opened, Effect.LoadIssue.class);
        assertTrue(model.state().open().work().issue().isPresent());
    }
}
