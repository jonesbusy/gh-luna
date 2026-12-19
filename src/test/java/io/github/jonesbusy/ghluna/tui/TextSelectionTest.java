package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.tui.event.KeyEvent;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** V leaves the mouse to the terminal's own selection, and a paste goes only where text is typed. */
class TextSelectionTest {

    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3");

    private static AppModel dashboard() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = find(model.start(), Effect.LoadDashboard.class).requestId();
        model.onDashboard(
                id,
                Dashboard.Group.MINE,
                new Items.Ready(List.of(WorkNavigationTest.pull(GH_LUNA, 42), WorkNavigationTest.pull(GH_LUNA, 43))));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));
        return model;
    }

    private static <T extends Effect> T find(Effect effect, Class<T> type) {
        if (effect instanceof Effect.Batch batch) {
            return batch.effects().stream()
                    .filter(type::isInstance)
                    .map(type::cast)
                    .findFirst()
                    .orElseThrow();
        }
        return type.cast(effect);
    }

    private static String keyword(AppModel model) {
        return model.state()
                .dashboard()
                .filter(model.state().dashboard().focus())
                .keyword();
    }

    private static String statusBar(AppModel model) {
        String frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
        List<String> lines = frame.lines().toList();
        return lines.getLast();
    }

    @Test
    void vIsTheToggleOnlyWhereLettersAreCommands() {
        assertEquals(Command.SELECT_TEXT, KeyMap.actionFor(KeyEvent.ofChar('V'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('V'), KeyMap.actionFor(KeyEvent.ofChar('V'), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type('V'), KeyMap.actionFor(KeyEvent.ofChar('V'), KeyMap.Mode.EDIT));
    }

    @Test
    void vReleasesTheMouseThenCapturesItAgain() {
        AppModel model = dashboard();
        assertFalse(model.mouseReleased());

        assertEquals(new Effect.MouseCapture(false), model.update(Command.SELECT_TEXT));
        assertTrue(model.mouseReleased());
        assertTrue(model.state().mouseReleased());

        assertEquals(new Effect.MouseCapture(true), model.update(Command.SELECT_TEXT));
        assertFalse(model.state().mouseReleased());
    }

    @Test
    void theNextKeyCapturesTheMouseAgainAndStillActs() {
        AppModel model = dashboard();
        model.update(Command.SELECT_TEXT);

        Effect effect = model.update(Command.MOVE_DOWN);

        assertEquals(new Effect.MouseCapture(true), effect);
        assertFalse(model.state().mouseReleased());
        assertEquals(
                43, model.state().dashboard().selected().orElseThrow().item().number());
    }

    @Test
    void theNextKeyKeepsItsOwnEffectAfterTheCapture() {
        AppModel model = dashboard();
        model.update(Command.SELECT_TEXT);

        Effect effect = model.update(Command.EXIT);

        assertEquals(new Effect.Batch(List.of(new Effect.MouseCapture(true), Effect.QUIT)), effect);
    }

    @Test
    void escOnlyEndsTheSelection() {
        AppModel model = dashboard();
        model.update(Command.START_FILTER);
        model.update(new Action.Type('4'));
        model.update(Command.SELECT_TEXT);

        assertEquals(new Effect.MouseCapture(true), model.update(Command.CLOSE_OVERLAY));

        assertFalse(model.state().mouseReleased());
        assertEquals("4", keyword(model));
        assertTrue(model.state().filtering());
    }

    @Test
    void aLetterTypedInAFilterCapturesTheMouseToo() {
        AppModel model = dashboard();
        model.update(Command.START_FILTER);
        model.update(Command.SELECT_TEXT);

        assertEquals(new Effect.MouseCapture(true), model.update(new Action.Type('4')));
        assertEquals("4", keyword(model));
    }

    @Test
    void vWorksOverTheHelpAndTheQuitQuestion() {
        AppModel model = dashboard();
        model.update(Command.TOGGLE_HELP);
        assertEquals(new Effect.MouseCapture(false), model.update(Command.SELECT_TEXT));
        assertTrue(model.state().helpVisible());
        model.update(Command.SELECT_TEXT);

        model.update(Command.TOGGLE_HELP);
        model.update(Command.QUIT);
        assertTrue(model.state().quitAsked());
        assertEquals(new Effect.MouseCapture(false), model.update(Command.SELECT_TEXT));
        assertTrue(model.state().quitAsked());
    }

    @Test
    void theStatusBarLeadsWithTheWayBackWhileTheMouseIsReleased() {
        AppModel model = dashboard();
        assertFalse(statusBar(model).contains("text selection"));

        model.update(Command.SELECT_TEXT);

        String bar = statusBar(model);
        assertTrue(bar.strip().startsWith("esc  end text selection"), bar);
        assertTrue(bar.contains("help"), bar);
        assertTrue(bar.contains("quit"), bar);
    }

    @Test
    void aPasteIntoTheFilterIsTypedOnOneLine() {
        AppModel model = dashboard();
        model.update(Command.START_FILTER);

        model.update(new Action.Paste("  43\nis:open \n"));

        assertEquals("43 is:open", keyword(model));
        assertTrue(model.state().filtering());
    }

    @Test
    void aPasteOnAListIsNeverRunAsKeys() {
        AppModel model = dashboard();
        AppState before = model.state();

        assertEquals(Effect.NONE, model.update(new Action.Paste("x\nq\n")));

        assertEquals(before, model.state());
    }
}
