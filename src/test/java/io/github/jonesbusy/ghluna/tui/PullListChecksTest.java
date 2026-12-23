package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.style.Style;
import io.github.jonesbusy.ghluna.github.CheckRollup;
import io.github.jonesbusy.ghluna.github.ReviewDecision;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The checks of each open pull request, on the dashboard and on a repository's pull requests tab. */
class PullListChecksTest {

    private static final CheckRollup PASSED = new CheckRollup(CheckRollup.State.SUCCESS, 4, 4);
    private static final CheckRollup FAILED = new CheckRollup(CheckRollup.State.FAILURE, 3, 4);
    private static final CheckRollup RUNNING = new CheckRollup(CheckRollup.State.PENDING, 1, 3);

    private static AppModel dashboard(WorkItem... pulls) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        model.update(Command.CLOSE_OVERLAY);
        model.onDashboard(model.state().dashboard().requestId(), Dashboard.Group.MINE, new Items.Ready(List.of(pulls)));
        return model;
    }

    /** The pull requests tab of a repository that lists {@code pulls}. */
    private static AppModel tab(WorkItem... pulls) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        model.onPulls(model.state().open().requestId(), new Items.Ready(List.of(pulls)));
        model.update(Command.NEXT_TAB);
        return model;
    }

    private static Buffer frame(AppModel model, Theme theme, int width) {
        return Frames.render(new AppView(theme, "1.2.3", TestClock.FIXED).render(model.state(), width, 24), width, 24);
    }

    private static String row(AppModel model, int number, int width) {
        return Frames.toPlainText(frame(model, Theme.MONO, width))
                .lines()
                .filter(line -> line.contains("#" + number + " "))
                .findFirst()
                .orElseThrow();
    }

    /** The style of the first cell of {@code text} on screen. */
    private static Style styleOf(Buffer buffer, String text) {
        for (int y = 0; y < buffer.height(); y++) {
            StringBuilder row = new StringBuilder();
            for (int x = 0; x < buffer.width(); x++) {
                row.append(buffer.get(x, y).symbol());
            }
            int at = row.indexOf(text);
            if (at >= 0) {
                return buffer.get(at, y).style();
            }
        }
        throw new AssertionError("Not on screen: " + text + "\n" + Frames.toPlainText(buffer));
    }

    private static WorkItem[] everyState() {
        return new WorkItem[] {
            PullFixtures.item(41).withChecks(PASSED),
            PullFixtures.item(42).withChecks(FAILED),
            PullFixtures.item(43).withChecks(RUNNING),
            PullFixtures.item(44).withChecks(CheckRollup.NONE),
            PullFixtures.item(45)
        };
    }

    @Test
    void bothListsShowTheMarkAndTheCountOfEachState() {
        for (AppModel model : List.of(dashboard(everyState()), tab(everyState()))) {
            assertTrue(row(model, 41, 120).contains("✓ 4/4"), row(model, 41, 120));
            assertTrue(row(model, 42, 120).contains("✗ 3/4"), row(model, 42, 120));
            assertTrue(row(model, 43, 120).contains("⋯ 1/3"), row(model, 43, 120));
            for (int none : List.of(44, 45)) {
                assertFalse(row(model, none, 120).matches(".*[✓✗⋯].*"), row(model, none, 120));
            }
        }
    }

    @Test
    void aNarrowTerminalKeepsTheMarkWithoutTheCount() {
        for (AppModel model : List.of(dashboard(everyState()), tab(everyState()))) {
            assertTrue(row(model, 41, 60).contains("✓ "), row(model, 41, 60));
            assertTrue(row(model, 42, 60).contains("✗ "), row(model, 42, 60));
            assertTrue(row(model, 43, 60).contains("⋯ "), row(model, 43, 60));
            assertFalse(row(model, 42, 60).contains("3/4"), row(model, 42, 60));
        }
    }

    @Test
    void theColoursAreThoseOfTheCommitListsAndMonochromeHasNone() {
        AppModel model = dashboard(everyState());
        Buffer colour = frame(model, Theme.RGB, 120);
        assertEquals(Optional.of(Theme.RGB.success()), styleOf(colour, "✓ 4/4").fg());
        assertEquals(Optional.of(Theme.RGB.error()), styleOf(colour, "✗ 3/4").fg());
        assertEquals(Optional.of(Theme.RGB.warning()), styleOf(colour, "⋯ 1/3").fg());

        Buffer mono = frame(model, Theme.MONO, 120);
        assertEquals(Optional.of(Theme.MONO.error()), styleOf(mono, "✗ 3/4").fg());
        assertNotEquals(styleOf(colour, "✗ 3/4").fg(), styleOf(mono, "✗ 3/4").fg());
        assertEquals(styleOf(mono, "✓ 4/4").fg(), styleOf(mono, "✗ 3/4").fg(), "the mark alone tells them apart");
    }

    @Test
    void theColumnTakesNoCellWithoutChecksToShow() {
        WorkItem closed = PullFixtures.item(41).withState(WorkItem.State.MERGED);
        String without = row(tab(PullFixtures.item(42), closed), 42, 120);

        assertEquals(without, row(tab(PullFixtures.item(42).withChecks(CheckRollup.NONE), closed), 42, 120));
        assertEquals(
                without,
                row(tab(PullFixtures.item(42), closed.withChecks(PASSED)), 42, 120),
                "a merged pull request shows no checks");
    }

    @Test
    void aCheckThatPassesMovesNoColumn() {
        String before =
                row(tab(PullFixtures.item(42).withChecks(new CheckRollup(CheckRollup.State.PENDING, 9, 12))), 42, 120);
        String after =
                row(tab(PullFixtures.item(42).withChecks(new CheckRollup(CheckRollup.State.PENDING, 10, 12))), 42, 120);

        assertEquals(before.replace("9/12 ", "10/12"), after);
    }

    @Test
    void theDashboardTakesTheChecksReadAfterItsRowsAndDropsThoseOfAnEarlierLoad() {
        AppModel model = dashboard(PullFixtures.item(41), PullFixtures.item(42).withChecks(PASSED));
        long id = model.state().dashboard().requestId();
        List<WorkItem> read = List.of(
                PullFixtures.item(41).withReview(ReviewDecision.NONE).withChecks(FAILED),
                PullFixtures.item(42).withReview(ReviewDecision.NONE).withChecks(CheckRollup.NONE));

        model.onDashboardDecisions(id - 1, read);
        assertFalse(row(model, 41, 120).contains("3/4"), "the checks of an earlier load are dropped");
        model.onDashboardDecisions(id, read);

        assertTrue(row(model, 41, 120).contains("✗ 3/4"), row(model, 41, 120));
        assertFalse(row(model, 42, 120).contains("4/4"), "a new commit without checks clears the old mark");

        // Rows whose checks were not read keep the last ones: nothing flickers
        model.onDashboardDecisions(id, List.of(PullFixtures.item(41)));
        assertTrue(row(model, 41, 120).contains("✗ 3/4"), row(model, 41, 120));
    }

    @Test
    void theChecksARepositoryListReadsShowOnTheDashboardToo() {
        AppModel model = dashboard(PullFixtures.item(41));
        model.update(Command.OPEN);
        AppModel other = tab(PullFixtures.item(41).withChecks(RUNNING));
        assertTrue(row(other, 41, 120).contains("⋯ 1/3"));

        Dashboard dashboard = model.state()
                .dashboard()
                .withDecisions(
                        ((Items.Ready) other.state().open().work().pulls().items()).items());

        assertEquals(
                Optional.of(RUNNING),
                dashboard.allRows(Dashboard.Group.MINE).getFirst().checks());
    }
}
