package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.tui.event.MouseButton;
import dev.tamboui.tui.event.MouseEvent;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Clicks and the wheel map to the same actions as keys, read from the frame the view draws. */
class MouseMapTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);
    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");

    private static AppModel dashboard() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = ((Effect.Batch) model.start())
                .effects().stream()
                        .filter(Effect.LoadDashboard.class::isInstance)
                        .map(Effect.LoadDashboard.class::cast)
                        .findFirst()
                        .orElseThrow()
                        .requestId();
        model.onDashboard(
                id,
                Dashboard.Group.MINE,
                new Items.Ready(List.of(WorkNavigationTest.pull(GH_LUNA, 42), WorkNavigationTest.pull(GH_LUNA, 43))));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of(WorkNavigationTest.issue(GH_LUNA, 7))));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboardDone(id, group);
        }
        return model;
    }

    private static Buffer screen(AppModel model) {
        return Frames.render(VIEW.render(model.state(), 80, 24), 80, 24);
    }

    /** A left click on the first cell of {@code text} on screen. */
    private static Action click(AppModel model, String text) {
        Buffer buffer = screen(model);
        for (int y = 0; y < buffer.height(); y++) {
            for (int x = 0; x < buffer.width(); x++) {
                if (startsAt(buffer, x, y, text)) {
                    return MouseMap.actionFor(MouseEvent.press(MouseButton.LEFT, x, y), buffer, false);
                }
            }
        }
        throw new AssertionError("\"" + text + "\" is not on screen:\n" + Frames.toPlainText(buffer));
    }

    private static boolean startsAt(Buffer buffer, int x, int y, String text) {
        StringBuilder found = new StringBuilder();
        for (int column = x; column < buffer.width() && found.length() < text.length(); column++) {
            if (!buffer.get(column, y).isContinuation()) {
                found.append(buffer.get(column, y).symbol());
            }
        }
        return found.toString().startsWith(text);
    }

    @Test
    void clickingSearchAndItsQueryFieldStartsEditing() {
        AppModel model = dashboard();
        model.update(click(model, "Search"));
        assertEquals(Screen.SEARCH, model.state().screen());
        model.update(click(model, "Type a GitHub query"));
        assertTrue(model.state().filtering());
    }

    @Test
    void clickingTheInboxTabShowsItAndARowOpensItsThread() {
        AppModel model = dashboard();
        long id = model.state().inbox().requestId();
        model.onInbox(id, List.of(InboxTest.REVIEW, InboxTest.MENTION));

        Action tab = click(model, "Inbox");
        assertEquals(Command.SHOW_INBOX, tab);
        model.update(tab);
        assertEquals(Screen.INBOX, model.state().screen());

        Action row = click(model, "#7");
        assertEquals(new Action.Pick(Optional.empty(), 1), row);
        model.update(row);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(7, model.state().open().work().issue().orElseThrow().number());
    }

    @Test
    void aClickNeverConfirmsAChangeOnTheInbox() {
        AppModel model = dashboard();
        model.onInbox(model.state().inbox().requestId(), List.of(InboxTest.REVIEW, InboxTest.MENTION));
        model.update(Command.SHOW_INBOX);
        model.update(Command.EDIT_TITLE);
        assertEquals(Effect.NONE, model.update(new Action.Pick(Optional.empty(), 1)));
        assertTrue(model.state().inbox().triage().proposed().isPresent());
    }

    @Test
    void theMiddleButtonPastesThePrimarySelectionEvenOverADialog() {
        Buffer buffer = screen(dashboard());
        assertEquals(
                Command.PASTE_SELECTION, MouseMap.actionFor(MouseEvent.press(MouseButton.MIDDLE, 5, 5), buffer, true));
        assertEquals(Command.NONE, MouseMap.actionFor(MouseEvent.press(MouseButton.RIGHT, 5, 5), buffer, false));
    }

    @Test
    void theWheelMovesTheSelectionLikeTheArrows() {
        Buffer buffer = screen(dashboard());
        assertEquals(Command.MOVE_UP, MouseMap.actionFor(MouseEvent.scrollUp(5, 5), buffer, false));
        assertEquals(Command.MOVE_DOWN, MouseMap.actionFor(MouseEvent.scrollDown(5, 5), buffer, true));
    }

    @Test
    void clickingATabSwitchesToIt() {
        AppModel model = dashboard();
        assertEquals(Command.SHOW_PICKER, click(model, "Repositories"));
        model.update(click(model, "Repositories"));
        assertEquals(Screen.PICKER, model.state().screen());
        assertEquals(Command.SHOW_DASHBOARD, click(model, "Dashboard"));
    }

    @Test
    void clickingTheAgentsTabShowsItStyledAsTheTabOnScreen() {
        AppModel model = dashboard();
        Action tab = click(model, "Agents");
        assertEquals(Command.SHOW_AGENTS, tab);
        model.update(tab);
        assertEquals(Screen.AGENTS, model.state().screen());

        Buffer buffer = screen(model);
        String header = Frames.toPlainText(buffer).lines().findFirst().orElseThrow();
        assertTrue(isActive(buffer, header.indexOf("Agents")));
        assertFalse(isActive(buffer, header.indexOf("Dashboard")));
        assertEquals(Command.SHOW_FEED, click(model, "Feed"));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.DASHBOARD, model.state().screen());
    }

    private static boolean isActive(Buffer buffer, int column) {
        return buffer.get(column, 0)
                .style()
                .effectiveModifiers()
                .equals(Theme.MONO.activeTab().effectiveModifiers());
    }

    @Test
    void clickingARepositoryTabSelectsIt() {
        AppModel model = dashboard();
        model.update(click(model, "#7"));
        // The click opened issue #7; Tab leaves it for the repository tabs
        assertTrue(model.state().open().work().issue().isPresent());
        model.update(Command.NEXT_TAB);
        // At 80 columns the tabs take their short labels, so the repository's name keeps its room
        assertEquals(Command.TAB_PULLS, click(model, "Pulls"));
        model.update(click(model, "Pulls"));
        assertEquals(Section.PULLS, model.state().open().work().section());
        assertEquals(Command.TAB_ACTIONS, click(model, "Actions"));
        assertEquals(Command.TAB_OVERVIEW, click(model, "Overview"));
    }

    @Test
    void clickingARowOpensItAsEnterWould() {
        AppModel model = dashboard();
        Action action = click(model, "#43");
        assertEquals(new Action.Pick(Optional.of(Dashboard.Group.MINE), 1), action);
        model.update(action);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(43, model.state().open().work().pull().orElseThrow().number());
    }

    @Test
    void clickingARowOfAnotherTileFocusesThatTile() {
        AppModel model = dashboard();
        Action action = click(model, "#7");
        assertEquals(new Action.Pick(Optional.of(Dashboard.Group.ASSIGNED), 0), action);
        model.update(action);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(Section.ISSUES, model.state().open().work().section());
    }

    @Test
    void clickingALinkOpensItInTheBrowser() {
        AppModel model = dashboard();
        Action action = click(model, "https://github.com/octocat/gh-luna/pull/42");
        assertEquals(new Action.OpenLink("https://github.com/octocat/gh-luna/pull/42"), action);
        Effect.OpenUrl open = assertInstanceOf(Effect.OpenUrl.class, model.update(action));
        assertEquals("https://github.com/octocat/gh-luna/pull/42", open.url());
    }

    @Test
    void aClickNeverConfirmsAProposal() {
        AppModel model = dashboard();
        model.update(Command.MARK);
        model.update(Command.APPROVE);
        assertTrue(model.state().dashboard().bulk().proposed().isPresent());
        assertEquals(Effect.NONE, model.update(click(model, "#43")));
        assertTrue(model.state().dashboard().bulk().proposed().isPresent());
    }

    @Test
    void clicksDoNothingUnderAnOverlayOrOnPlainText() {
        AppModel model = dashboard();
        Buffer buffer = screen(model);
        assertEquals(Command.NONE, MouseMap.actionFor(MouseEvent.press(MouseButton.LEFT, 0, 23), buffer, false));
        assertEquals(Command.NONE, MouseMap.actionFor(MouseEvent.press(MouseButton.LEFT, 20, 0), buffer, true));
        assertEquals(Command.NONE, MouseMap.actionFor(MouseEvent.press(MouseButton.RIGHT, 20, 0), buffer, false));
        assertEquals(Command.NONE, MouseMap.actionFor(MouseEvent.press(MouseButton.LEFT, 200, 0), buffer, false));
    }
}
