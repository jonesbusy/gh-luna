package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The dashboard, the repository tabs and how they lead to each other. */
class WorkNavigationTest {

    private static final Path ROOT = Path.of("/work");
    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef DOTFILES = new RepoRef("octocat", "dotfiles");

    static WorkItem pull(RepoRef repo, int number) {
        return pull(repo, number, List.of());
    }

    static WorkItem pull(RepoRef repo, int number, List<String> labels) {
        return new WorkItem(
                WorkItem.Kind.PULL_REQUEST,
                repo,
                number,
                "Change " + number,
                "octocat",
                WorkItem.State.OPEN,
                false,
                Optional.of("feat/" + number),
                labels,
                Instant.parse("2026-12-12T10:00:00Z"),
                "https://github.com/" + repo.fullName() + "/pull/" + number);
    }

    static WorkItem issue(RepoRef repo, int number) {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                repo,
                number,
                "Problem " + number,
                "jdoe",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of("bug"),
                Instant.parse("2026-12-11T08:00:00Z"),
                "https://github.com/" + repo.fullName() + "/issues/" + number);
    }

    private static AppModel outsideAClone() {
        return new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), false), TestClock.FIXED);
    }

    /** The repository list, as --pick shows it. */
    private static AppModel picker() {
        return new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), true), TestClock.FIXED);
    }

    private static AppModel insideAClone() {
        Remote remote = new Remote("origin", "git@github.com:octocat/gh-luna.git");
        LocalClone clone = new LocalClone(GH_LUNA, ROOT.resolve("gh-luna"), new Match(remote, GH_LUNA));
        return new AppModel(new AppModel.Startup(ROOT, Optional.of(clone), Optional.empty(), false), TestClock.FIXED);
    }

    /** The first effect of the type, searching inside batches (which can be nested). */
    private static <T extends Effect> T find(Effect effect, Class<T> type) {
        return flatten(effect).stream()
                .filter(type::isInstance)
                .map(type::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no " + type.getSimpleName() + " in " + effect));
    }

    private static List<Effect> flatten(Effect effect) {
        if (effect instanceof Effect.Batch batch) {
            return batch.effects().stream()
                    .flatMap(child -> flatten(child).stream())
                    .toList();
        }
        return List.of(effect);
    }

    private static long dashboardRequest(AppModel model) {
        return find(model.start(), Effect.LoadDashboard.class).requestId();
    }

    @Test
    void gOpensTheRepositoryAndEscReturnsToTheList() {
        AppModel model = outsideAClone();
        model.onDashboard(dashboardRequest(model), Dashboard.Group.MINE, new Items.Ready(List.of(pull(GH_LUNA, 42))));
        model.update(Command.COPILOT);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(GH_LUNA, model.state().open().repo());
        assertEquals(Section.OVERVIEW, model.state().open().work().section());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.DASHBOARD, model.state().screen());
    }

    @Test
    void tabCyclesThroughTheStartPagesAndMakesEachOneHome() {
        AppModel model = outsideAClone();
        dashboardRequest(model);

        model.update(Command.NEXT_TAB);
        assertEquals(Screen.SEARCH, model.state().screen());
        assertEquals(Screen.SEARCH, model.state().home());

        model.update(Command.NEXT_TAB);
        assertEquals(Screen.INBOX, model.state().screen());
        assertEquals(Screen.INBOX, model.state().home());

        model.update(Command.NEXT_TAB);
        assertEquals(Screen.FEED, model.state().screen());
        assertEquals(Screen.FEED, model.state().home());

        model.update(Command.NEXT_TAB);
        assertEquals(Screen.AGENTS, model.state().screen());
        assertTrue(model.state().agents().rows().isEmpty(), "with no run either");

        model.update(Command.NEXT_TAB);
        assertEquals(Screen.PICKER, model.state().screen());
        assertEquals(Screen.PICKER, model.state().home());

        model.update(Command.NEXT_TAB);
        assertEquals(Screen.DASHBOARD, model.state().screen());

        model.update(Command.PREVIOUS_TAB);
        assertEquals(Screen.PICKER, model.state().screen());
        model.update(Command.PREVIOUS_TAB);
        assertEquals(Screen.AGENTS, model.state().screen());
        model.update(Command.PREVIOUS_TAB);
        assertEquals(Screen.FEED, model.state().screen());
        model.update(Command.PREVIOUS_TAB);
        assertEquals(Screen.INBOX, model.state().screen());
        model.update(Command.PREVIOUS_TAB);
        assertEquals(Screen.SEARCH, model.state().screen());
        model.update(Command.PREVIOUS_TAB);
        assertEquals(Screen.DASHBOARD, model.state().screen());
        assertEquals(Screen.DASHBOARD, model.state().home());
    }

    @Test
    void tabCyclesTheRepositoryTabsBothWays() {
        AppModel model = insideAClone();
        model.start();
        assertEquals(Section.OVERVIEW, model.state().open().work().section());

        model.update(Command.NEXT_TAB);
        assertEquals(Section.PULLS, model.state().open().work().section());
        model.update(Command.NEXT_TAB);
        assertEquals(Section.ISSUES, model.state().open().work().section());
        model.update(Command.NEXT_TAB);
        assertEquals(Section.ACTIONS, model.state().open().work().section());
        model.update(Command.NEXT_TAB);
        assertEquals(Section.RELEASES, model.state().open().work().section());
        model.update(Command.NEXT_TAB);
        assertEquals(Section.AGENTS, model.state().open().work().section());
        model.update(Command.NEXT_TAB);
        assertEquals(Section.OVERVIEW, model.state().open().work().section());

        model.update(Command.PREVIOUS_TAB);
        assertEquals(Section.AGENTS, model.state().open().work().section());
        model.update(Command.PREVIOUS_TAB);
        assertEquals(Section.RELEASES, model.state().open().work().section());
        assertEquals(Screen.REPOSITORY, model.state().screen());
    }

    @Test
    void tabFromAPullRequestOpenedFromTheDashboardGoesBackToTheRepository() {
        AppModel model = outsideAClone();
        long id = dashboardRequest(model);
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(pull(GH_LUNA, 42))));
        model.update(Command.OPEN);

        model.update(Command.NEXT_TAB);

        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(GH_LUNA, model.state().open().repo());
        assertTrue(model.state().open().work().pull().isEmpty());
    }

    @Test
    void tabDoesNothingWhileHelpIsOpen() {
        AppModel model = insideAClone();
        model.start();
        model.update(Command.TOGGLE_HELP);
        model.update(Command.NEXT_TAB);
        assertEquals(Section.OVERVIEW, model.state().open().work().section());
    }

    @Test
    void startsOnTheDashboardOutsideAClone() {
        AppState state = outsideAClone().state();
        assertEquals(Screen.DASHBOARD, state.screen());
        assertEquals(Screen.DASHBOARD, state.home());
    }

    @Test
    void aDashboardPullRequestOpensItsPullRequestScreenDirectly() {
        AppModel model = outsideAClone();
        long id = dashboardRequest(model);
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(pull(GH_LUNA, 42))));

        Effect effect = model.update(Command.OPEN);

        AppState state = model.state();
        assertEquals(Screen.REPOSITORY, state.screen());
        assertEquals(Screen.DASHBOARD, state.home());
        assertEquals(GH_LUNA, state.open().repo());
        assertEquals(42, state.open().work().pull().orElseThrow().number());
        Effect.LoadPull load = find(effect, Effect.LoadPull.class);
        assertEquals(42, load.number());
        assertEquals(state.open().requestId(), load.requestId());
        find(effect, Effect.LoadWork.class);
    }

    @Test
    void escFromAPullRequestOpenedFromTheDashboardGoesBackToTheDashboard() {
        AppModel model = outsideAClone();
        long id = dashboardRequest(model);
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(pull(GH_LUNA, 42))));
        model.update(Command.OPEN);

        model.update(Command.CLOSE_OVERLAY);

        assertEquals(Screen.DASHBOARD, model.state().screen());
        assertTrue(model.state().open().work().pull().isEmpty());
    }

    @Test
    void escFromAPullRequestOpenedOnThePullsTabGoesBackToThatTab() {
        AppModel model = insideAClone();
        model.start();
        model.update(Command.TAB_PULLS);
        model.onPulls(model.state().open().requestId(), new Items.Ready(List.of(pull(GH_LUNA, 42))));
        model.update(Command.OPEN);

        model.update(Command.CLOSE_OVERLAY);

        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertTrue(model.state().open().work().pull().isEmpty());
        assertEquals(Section.PULLS, model.state().open().work().section());
    }

    @Test
    void anIssueItemOpensTheIssueOnItsRepositorysIssuesTab() {
        AppModel model = outsideAClone();
        long id = dashboardRequest(model);
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of(issue(DOTFILES, 7))));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));

        model.update(Command.OPEN);

        assertEquals(DOTFILES, model.state().open().repo());
        assertEquals(Section.ISSUES, model.state().open().work().section());
        IssueScreen issue = model.state().open().work().issue().orElseThrow();
        assertEquals(7, issue.number());
        assertTrue(issue.fromDashboard());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.DASHBOARD, model.state().screen());
    }

    @Test
    void escFromARepositoryReturnsToTheDashboardItCameFrom() {
        AppModel model = outsideAClone();
        long id = dashboardRequest(model);
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(pull(GH_LUNA, 42))));
        model.update(Command.OPEN);

        model.update(Command.CLOSE_OVERLAY);

        assertEquals(Screen.DASHBOARD, model.state().screen());
    }

    @Test
    void dShowsTheDashboardFromTheRepositoryListAndLoadsItOnce() {
        AppModel model = picker();

        Effect first = model.update(Command.SHOW_DASHBOARD);

        assertEquals(Screen.DASHBOARD, model.state().screen());
        assertEquals(Screen.DASHBOARD, model.state().home());
        find(first, Effect.LoadDashboard.class);
        assertEquals(Effect.NONE, model.update(Command.SHOW_DASHBOARD));
    }

    @Test
    void theRepositoryListIsHomeAfterPFromTheDashboard() {
        AppModel model = outsideAClone();
        dashboardRequest(model);

        model.update(Command.SHOW_PICKER);

        assertEquals(Screen.PICKER, model.state().screen());
        assertEquals(Screen.PICKER, model.state().home());
    }

    @Test
    void theNumberKeysSelectTheTabsOfAnOpenRepository() {
        AppModel model = insideAClone();
        assertEquals(Section.OVERVIEW, model.state().open().work().section());

        model.update(Command.TAB_PULLS);
        assertEquals(Section.PULLS, model.state().open().work().section());
        model.update(Command.TAB_ISSUES);
        assertEquals(Section.ISSUES, model.state().open().work().section());
        model.update(Command.TAB_OVERVIEW);
        assertEquals(Section.OVERVIEW, model.state().open().work().section());
    }

    @Test
    void theNumberKeysDoNothingOnTheStartPages() {
        AppModel model = outsideAClone();
        model.update(Command.TAB_PULLS);
        assertEquals(Screen.DASHBOARD, model.state().screen());
    }

    @Test
    void enterAndSyncDoNothingOnTheListTabs() {
        AppModel model = insideAClone();
        model.update(Command.TAB_PULLS);

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(Effect.NONE, model.update(Command.SYNC_FORK));
        assertTrue(model.state().open().proposed().isEmpty());
        assertTrue(model.state().open().running().isEmpty());
    }

    @Test
    void arrowsMoveTheSelectionOnTheListTabOnly() {
        AppModel model = insideAClone();
        model.update(Command.TAB_PULLS);
        model.onPulls(model.state().open().requestId(), new Items.Ready(List.of(pull(GH_LUNA, 42), pull(GH_LUNA, 43))));

        model.update(Command.MOVE_DOWN);
        assertEquals(1, model.state().open().work().pulls().clampedCursor());
        model.update(Command.END);
        assertEquals(1, model.state().open().work().pulls().clampedCursor());
    }

    @Test
    void theArrowsStayInsideTheFocusedTile() {
        AppModel model = outsideAClone();
        long id = dashboardRequest(model);
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(pull(GH_LUNA, 42), pull(GH_LUNA, 43))));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of(pull(DOTFILES, 50))));

        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.END);

        assertEquals(43, selectedNumber(model));
        model.update(Command.MOVE_UP);
        model.update(Command.MOVE_UP);
        assertEquals(42, selectedNumber(model));
    }

    @Test
    void pageKeysMoveBetweenTilesAndEachTileKeepsItsSelection() {
        AppModel model = outsideAClone();
        long id = dashboardRequest(model);
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(pull(GH_LUNA, 42), pull(GH_LUNA, 43))));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of(issue(DOTFILES, 7))));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));
        model.update(Command.MOVE_DOWN);

        // An empty tile takes the focus too, so PgDn always moves exactly one tile
        model.update(Command.PAGE_DOWN);
        assertEquals(Dashboard.Group.REVIEW, model.state().dashboard().focus());
        assertTrue(model.state().dashboard().selected().isEmpty());

        model.update(Command.PAGE_DOWN);
        assertEquals(Dashboard.Group.ASSIGNED, model.state().dashboard().focus());
        assertEquals(7, selectedNumber(model));

        // The last tile stops the focus
        model.update(Command.PAGE_DOWN);
        model.update(Command.PAGE_DOWN);
        assertEquals(Dashboard.Group.REVIEWED, model.state().dashboard().focus());

        model.update(Command.PAGE_UP);
        model.update(Command.PAGE_UP);
        model.update(Command.PAGE_UP);
        model.update(Command.PAGE_UP);
        assertEquals(Dashboard.Group.MINE, model.state().dashboard().focus());
        assertEquals(43, selectedNumber(model));
    }

    @Test
    void aReviewedPullRequestShowsOnlyWhereNoOtherTileListsIt() {
        AppModel model = outsideAClone();
        long id = dashboardRequest(model);
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of(pull(DOTFILES, 50))));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of()));
        model.onDashboard(
                id, Dashboard.Group.REVIEWED, new Items.Ready(List.of(pull(DOTFILES, 50), pull(DOTFILES, 100))));

        Dashboard dashboard = model.state().dashboard();
        assertEquals(List.of(50), numbers(dashboard.rows(Dashboard.Group.REVIEW)));
        assertEquals(List.of(100), numbers(dashboard.rows(Dashboard.Group.REVIEWED)));
    }

    private static List<Integer> numbers(List<WorkItem> items) {
        return items.stream().map(WorkItem::number).toList();
    }

    @Test
    void theFocusFollowsTheFirstResultsUntilTheUserMovesIt() {
        AppModel model = outsideAClone();
        long id = dashboardRequest(model);
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of(pull(DOTFILES, 50))));
        assertEquals(Dashboard.Group.REVIEW, model.state().dashboard().focus());

        // Back on the empty first tile by choice: a later result must not pull the focus away again
        model.update(Command.PAGE_UP);
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of(issue(DOTFILES, 7))));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));
        assertEquals(Dashboard.Group.MINE, model.state().dashboard().focus());
    }

    private static int selectedNumber(AppModel model) {
        return model.state().dashboard().selected().orElseThrow().item().number();
    }

    @Test
    void aStaleDashboardResultIsDropped() {
        AppModel model = outsideAClone();
        long first = dashboardRequest(model);
        // The first load has finished, so r reads again; a result of it that arrives late is dropped
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboardDone(first, group);
        }
        long second =
                find(model.update(Command.REFRESH), Effect.LoadDashboard.class).requestId();

        model.onDashboard(first, Dashboard.Group.MINE, new Items.Ready(List.of(pull(GH_LUNA, 1))));
        assertInstanceOf(Items.Loading.class, model.state().dashboard().items(Dashboard.Group.MINE));

        model.onDashboard(second, Dashboard.Group.MINE, new Items.Ready(List.of(pull(GH_LUNA, 2))));
        assertEquals(
                2, model.state().dashboard().selected().orElseThrow().item().number());
    }

    @Test
    void aStaleListResultIsDropped() {
        AppModel model = insideAClone();
        long first = find(model.start(), Effect.LoadWork.class).requestId();
        model.onRepoDone(first);
        model.onWorkDone(first);
        long second = find(model.update(Command.REFRESH), Effect.LoadWork.class).requestId();

        model.onPulls(first, new Items.Ready(List.of(pull(GH_LUNA, 1))));
        assertInstanceOf(
                Items.Loading.class, model.state().open().work().pulls().items());
        assertFalse(model.state().open().work().pulls().items() instanceof Items.Ready);

        model.onPulls(second, new Items.Ready(List.of(pull(GH_LUNA, 2))));
        assertInstanceOf(Items.Ready.class, model.state().open().work().pulls().items());
    }
}
