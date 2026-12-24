package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
 * The keyword of the issues tab on a list that holds only the newest part of GitHub's: Enter asks GitHub's search, and
 * what it finds shows beside the issues the list holds, for that keyword only.
 */
class SearchOnGitHubTest {

    private static final int FIRST = 300;

    private static WorkItem issue(int number, String title, long minutesAgo) {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                PullFixtures.GH_LUNA,
                number,
                title,
                "bob",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of(),
                TestClock.NOW.minusSeconds(60L * minutesAgo),
                "https://github.com/octocat/gh-luna/issues/" + number);
    }

    /** The newest issues, one of them about a crash, numbered away from the fixtures' #7 and #42. */
    private static List<WorkItem> newest() {
        List<WorkItem> items = new ArrayList<>();
        for (int number = 10_000 + FIRST; number > 10_000; number--) {
            items.add(issue(number, number == 10_250 ? "Crash on start" : "Issue " + number, 10_000 + FIRST - number));
        }
        return items;
    }

    /** An older crash GitHub's search finds, beyond the issues the list holds. */
    private static final WorkItem OLDER = issue(9_000, "Crash when the window closes", 2_000);

    private static AppModel onIssues(boolean more) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onIssues(
                model.state().open().listsId(),
                new Items.Ready(
                        newest(),
                        Optional.empty(),
                        more,
                        WorkClient.FIRST_PAGES,
                        false,
                        more ? OptionalInt.of(3047) : OptionalInt.of(FIRST)));
        model.update(Command.TAB_ISSUES);
        return model;
    }

    private static void type(AppModel model, String text) {
        model.update(Command.START_FILTER);
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static Pane issues(AppModel model) {
        return model.state().open().work().issues();
    }

    private static List<Integer> shown(AppModel model) {
        return issues(model).rows().stream().map(WorkItem::number).toList();
    }

    private static String screen(AppModel model) {
        return Frames.toPlainText(Frames.render(
                new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 120, 40), 120, 40));
    }

    private static Items found(WorkItem... items) {
        return new Items.Ready(List.of(items), Optional.empty(), true, 1, false, OptionalInt.of(148));
    }

    @Test
    void enterWhileTypingAsksGitHubsSearchInsteadOfOpening() {
        AppModel model = onIssues(true);
        type(model, "crash -label:bug");
        assertEquals(KeyMap.SEARCH_HINTS, AppView.hintsFor(model.state()));
        assertTrue(screen(model).contains("Enter searches all of GitHub's issues"), screen(model));

        Effect.SearchWork search = assertInstanceOf(Effect.SearchWork.class, model.update(Command.OPEN));

        assertFalse(search.pullRequests());
        assertEquals("repo:octocat/gh-luna is:issue is:open crash -label:bug", search.terms());
        assertFalse(issues(model).filter().typing(), "the keys are commands again");
        assertTrue(screen(model).contains("Searching GitHub for the issues matching \"crash -label:bug\""));
    }

    @Test
    void whatGitHubFoundShowsBesideTheListsOwnMatches() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);
        assertEquals(List.of(10_250), shown(model));

        model.onSearchWork(search.requestId(), false, 1, found(issue(10_250, "Crash on start", 50), OLDER));

        assertEquals(List.of(10_250, 9_000), shown(model));
        String screen = screen(model);
        assertTrue(screen.contains("2 of 148 found on GitHub"), screen);
    }

    @Test
    void enterOnceTypingEndsOpensTheIssueUnderTheCursor() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);
        model.onSearchWork(search.requestId(), false, 1, found(OLDER));

        assertFalse(model.update(Command.OPEN) instanceof Effect.SearchWork);
    }

    @Test
    void theSameKeywordTypedAgainIsSearchedAgainAsFarAsItWasRead() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);
        model.onSearchWork(search.requestId(), false, 1, foundPage(5_000, 100, 1, 250, 400));
        Effect.SearchWork more = (Effect.SearchWork) model.update(Command.END);
        model.onSearchWork(more.requestId(), false, 2, foundPage(4_900, 100, 2, 250, 600));

        // Typed away and back to the same keyword: Enter searches, it does not open the first issue
        model.update(Command.START_FILTER);
        model.update(new Action.Type('x'));
        model.update(Command.BACKSPACE);
        assertEquals(KeyMap.SEARCH_HINTS, AppView.hintsFor(model.state()));
        Effect.SearchWork again = assertInstanceOf(Effect.SearchWork.class, model.update(Command.OPEN));

        assertEquals(search.terms(), again.terms());
        assertEquals(1, again.from());
        assertEquals(2, again.count());
        assertEquals(201, shown(model).size(), "what was found stays until the answer replaces it");

        // While that search runs, Enter does not ask it twice
        model.update(Command.START_FILTER);
        assertFalse(model.update(Command.OPEN) instanceof Effect.SearchWork);
    }

    @Test
    void anotherKeywordLeavesWhatWasFoundOutAndEscGivesTheListBack() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);
        model.onSearchWork(search.requestId(), false, 1, found(OLDER));

        model.update(Command.START_FILTER);
        model.update(new Action.Type('x'));
        assertEquals(List.of(), shown(model), "\"crashx\" was not searched");

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(FIRST, shown(model).size(), "the list as it was, without what GitHub found");
    }

    @Test
    void aListThatHoldsEveryIssueIsFilteredHereAndEnterOpens() {
        AppModel model = onIssues(false);
        type(model, "crash");
        assertEquals(KeyMap.FILTER_HINTS, AppView.hintsFor(model.state()));

        assertFalse(model.update(Command.OPEN) instanceof Effect.SearchWork);
    }

    @Test
    void anAnswerToAnEarlierSearchIsDropped() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork first = (Effect.SearchWork) model.update(Command.OPEN);
        model.onSearchWork(first.requestId(), false, 1, new Items.Failed("Server Error"));
        assertTrue(screen(model).contains("Cannot search GitHub: Server Error"), screen(model));

        // A failed search is asked again on Enter
        model.update(Command.START_FILTER);
        Effect.SearchWork again = assertInstanceOf(Effect.SearchWork.class, model.update(Command.OPEN));
        model.onSearchWork(first.requestId(), false, 1, found(OLDER));
        assertEquals(List.of(10_250), shown(model));

        model.onSearchWork(again.requestId(), false, 1, found(OLDER));
        assertEquals(List.of(10_250, 9_000), shown(model));
    }

    @Test
    void aRefreshSearchesAgainAndKeepsWhatWasFoundMeanwhile() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);
        model.onSearchWork(search.requestId(), false, 1, found(OLDER));

        Effect.Batch refresh = assertInstanceOf(Effect.Batch.class, model.update(Command.REFRESH));

        Effect.SearchWork again = refresh.effects().stream()
                .filter(Effect.SearchWork.class::isInstance)
                .map(Effect.SearchWork.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(search.terms(), again.terms());
        assertEquals(List.of(10_250, 9_000), shown(model));
    }

    @Test
    void aRefreshKeepsStaleFoundRowsAndTheCursorOnTheirItem() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);
        model.onSearchWork(search.requestId(), false, 1, found(issue(8_000, "Crash in 2026", 60 * 24 * 60)));
        model.update(Command.MOVE_DOWN);
        assertEquals(8_000, issues(model).selected().orElseThrow().number());

        model.update(Command.REFRESH);

        assertEquals(List.of(10_250, 8_000), shown(model), "the stale row stays while GitHub is searched again");
        assertEquals(0, issues(model).staleHidden());
        assertEquals(8_000, issues(model).selected().orElseThrow().number());
    }

    @Test
    void closedIssuesAreSearchedWithTheListThatHoldsThem() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);
        model.onSearchWork(search.requestId(), false, 1, found(OLDER));

        Effect.Batch closed = assertInstanceOf(Effect.Batch.class, model.update(Command.CHANGE_SCOPE));

        Effect.SearchWork again = closed.effects().stream()
                .filter(Effect.SearchWork.class::isInstance)
                .map(Effect.SearchWork.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals("repo:octocat/gh-luna is:issue crash", again.terms());
    }

    @Test
    void aFoundIssueClosedHereLeavesTheOpenList() {
        Pane pane = new Pane(new Items.Ready(newest(), Optional.empty(), true), 0, ListFilter.initial())
                .withFilter(new ListFilter("crash", false, true, TestClock.NOW))
                .searching(1)
                .searched(1, found(OLDER));
        assertEquals(
                List.of(10_250, 9_000),
                pane.rows().stream().map(WorkItem::number).toList());

        Pane closed = pane.filtered(item -> item.number() != 9_000, TestClock.NOW);

        assertEquals(
                List.of(10_250), closed.rows().stream().map(WorkItem::number).toList());
    }

    /** A page of what GitHub's search found: issues numbered down from {@code first}, from page {@code page}. */
    private static Items foundPage(int first, int count, int page, int total, long minutesAgo) {
        List<WorkItem> items = new ArrayList<>();
        for (int number = first; number > first - count; number--) {
            items.add(issue(number, "Crash " + number, minutesAgo + first - number));
        }
        return new Items.Ready(items, Optional.empty(), true, page, false, OptionalInt.of(total));
    }

    @Test
    void whatWasSearchedShowsEvenWhenStale() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);

        // Two months without activity: hidden as stale in the list as it opens
        model.onSearchWork(search.requestId(), false, 1, found(issue(8_000, "Crash in 2026", 60 * 24 * 60)));

        assertEquals(List.of(10_250, 8_000), shown(model));
        assertEquals(0, issues(model).staleHidden());
        assertFalse(screen(model).contains("stale hidden"), screen(model));
    }

    @Test
    void scrollingToTheEndOfWhatWasFoundReadsItsNextPage() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);
        model.onSearchWork(search.requestId(), false, 1, foundPage(5_000, 100, 1, 250, 400));

        // The list does not read older pages of its own: what GitHub found reaches further
        Effect.SearchWork more = assertInstanceOf(Effect.SearchWork.class, model.update(Command.END));
        assertEquals(search.terms(), more.terms());
        assertEquals(2, more.from());
        assertEquals(1, more.count());
        assertTrue(screen(model).contains("Reading more issues GitHub found"), screen(model));
        assertEquals(Effect.NONE, model.update(Command.MOVE_UP), "one read at a time");

        model.update(Command.END);
        WorkItem selected = issues(model).selected().orElseThrow();
        model.onSearchWork(more.requestId(), false, 2, foundPage(4_900, 100, 2, 250, 600));

        assertEquals(201, shown(model).size());
        assertEquals(selected, issues(model).selected().orElseThrow(), "the cursor stays on its issue");
        assertTrue(screen(model).contains("200 of 250 found on GitHub"), screen(model));
    }

    @Test
    void moreOfAnEarlierSearchIsDropped() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);
        model.onSearchWork(search.requestId(), false, 1, foundPage(5_000, 100, 1, 250, 400));
        Effect.SearchWork more = (Effect.SearchWork) model.update(Command.END);

        Effect.Batch refresh = (Effect.Batch) model.update(Command.REFRESH);
        model.onSearchWork(more.requestId(), false, 2, foundPage(4_900, 100, 2, 250, 600));

        assertEquals(101, shown(model).size());
        Effect.SearchWork again = refresh.effects().stream()
                .filter(Effect.SearchWork.class::isInstance)
                .map(Effect.SearchWork.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(1, again.from());
        assertEquals(1, again.count());
    }

    @Test
    void aRefreshReadsAgainAsMuchOfWhatWasFoundAsWasRead() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);
        model.onSearchWork(search.requestId(), false, 1, foundPage(5_000, 100, 1, 250, 400));
        Effect.SearchWork more = (Effect.SearchWork) model.update(Command.END);
        model.onSearchWork(more.requestId(), false, 2, foundPage(4_900, 100, 2, 250, 600));

        Effect.Batch refresh = (Effect.Batch) model.update(Command.REFRESH);

        Effect.SearchWork again = refresh.effects().stream()
                .filter(Effect.SearchWork.class::isInstance)
                .map(Effect.SearchWork.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(1, again.from());
        assertEquals(2, again.count());
    }

    @Test
    void theSearchSaysWhenItListsNoMore() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);

        model.onSearchWork(search.requestId(), false, 1, foundPage(5_000, 100, WorkClient.LAST_FOUND_PAGE, 5_000, 400));
        model.update(Command.END);

        assertTrue(
                screen(model).contains("GitHub's search lists no more than 1000: narrow the keyword"), screen(model));
    }

    @Test
    void whatGitHubFoundTakesItsPlaceInTheOrderOfTheTab() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);

        model.onSearchWork(search.requestId(), false, 1, found(OLDER, issue(8_500, "Crash minutes ago", 1)));

        assertEquals(List.of(8_500, 10_250, 9_000), shown(model), "the most recently updated first");
    }

    @Test
    void theMarkOnAnItemGitHubFoundStaysAfterARefresh() {
        AppModel model = onIssues(true);
        type(model, "crash");
        Effect.SearchWork search = (Effect.SearchWork) model.update(Command.OPEN);
        model.onSearchWork(search.requestId(), false, 1, found(OLDER));
        model.update(Command.END);
        model.update(Command.MARK);
        assertEquals(1, model.state().open().work().bulk().marked().size());

        model.update(Command.REFRESH);
        long lists = model.state().open().listsId();
        model.onPulls(lists, new Items.Ready(List.of()));
        model.onIssues(lists, new Items.Ready(newest()));
        model.onWorkDone(lists);

        assertEquals(1, model.state().open().work().bulk().marked().size());
    }
}
