package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TextSelectionTest {

    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");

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

    @Test
    void terminalKeepsSelectionAndSendsBracketedPaste() {
        var config = GhLunaApp.terminalConfig();
        assertFalse(config.mouseCapture());
        assertTrue(config.bracketedPaste());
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
