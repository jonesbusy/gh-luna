package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.frame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.StackPlace;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** A stacked pull request shows its place in the lists, as text, from the list's own read. */
class StackListsTest {

    private static final StackPlace THIRD_OF_FIVE = new StackPlace(397, 3, 5, "main");

    private static WorkItem stacked() {
        return PullFixtures.item(42).withStack(Optional.of(THIRD_OF_FIVE));
    }

    /** The pull requests tab: #42 the third of stack #397, #43 in no stack. */
    private static AppModel pullsTab() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_PULLS);
        model.onPulls(model.state().open().listsId(), new Items.Ready(List.of(stacked(), PullFixtures.item(43))));
        return model;
    }

    @Test
    void aStackedPullRequestShowsItsPlaceBesideAPlainOne80x24() throws IOException {
        assertGolden("pulls-stacked-80x24.txt", pullsTab(), 80, 24);
    }

    @Test
    void aStackedPullRequestShowsItsPlaceBesideAPlainOne120x24() throws IOException {
        assertGolden("pulls-stacked-120x24.txt", pullsTab(), 120, 24);
    }

    @Test
    void theMarkFitsANarrowTerminal60x16() throws IOException {
        assertGolden("pulls-stacked-60x16.txt", pullsTab(), 60, 16);
    }

    @Test
    void theLineUnderTheListNamesTheStackAndItsBase() {
        String frame = frame(pullsTab(), 120, 24);

        assertTrue(frame.contains("⧉ 3/5 Add the thing"), frame);
        assertTrue(frame.contains("stack #397 · 3 of 5 · into main"), frame);
    }

    @Test
    void thePlainPullRequestHasNoMark() {
        AppModel model = pullsTab();
        model.update(Command.MOVE_DOWN);

        String frame = frame(model, 80, 24);

        assertFalse(frame.contains("stack #"), frame);
        assertEquals("", AppView.stackTag(PullFixtures.item(43)));
    }

    @Test
    void theMarkGoesBeforeTheTitleDoesOnAShortRow() {
        String narrow = frame(pullsTab(), 40, 16);

        assertFalse(narrow.contains("⧉"), narrow);
    }

    @Test
    void theDashboardMarksAStackedPullRequestToo() throws IOException {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = Effects.find(model.start(), Effect.LoadDashboard.class).requestId();
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(stacked(), PullFixtures.item(43))));
        for (Dashboard.Group group : Dashboard.Group.values()) {
            if (group != Dashboard.Group.MINE) {
                model.onDashboard(id, group, new Items.Ready(List.of()));
            }
            model.onDashboardDone(id, group);
        }
        assertGolden("dashboard-stacked-80x24.txt", model, 80, 24);
    }

    @Test
    void isStackedKeepsTheStackedPullRequestsAndStaysOffGitHubsSearch() {
        List<WorkItem> items = List.of(stacked(), PullFixtures.item(43));
        ListFilter filter = new ListFilter("is:stacked", false, false, Instant.EPOCH);

        assertEquals(
                List.of(42), filter.apply(items).stream().map(WorkItem::number).toList());
        assertEquals(
                List.of(43),
                new ListFilter("-is:stacked", false, false, Instant.EPOCH)
                        .apply(items).stream().map(WorkItem::number).toList());
        assertTrue(ListFilter.QUALIFIERS.contains("is:stacked"));
        assertFalse(RepoSearch.onGitHub(FilterQuery.parse("is:stacked").terms().getFirst()));
    }

    @Test
    void thePullRequestsHeaderNamesItsStack80x24() throws IOException {
        AppModel model =
                PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean().withStack(Optional.of(THIRD_OF_FIVE))));
        assertGolden("pull-stacked-80x24.txt", model, 80, 24);
    }
}
