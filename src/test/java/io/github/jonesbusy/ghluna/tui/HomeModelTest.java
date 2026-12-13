package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.LookupResult;
import io.github.jonesbusy.ghluna.github.Viewer;
import org.junit.jupiter.api.Test;

class HomeModelTest {

    private static final LookupResult SIGNED_IN = new LookupResult.SignedIn(new Viewer("octocat", null), "GH_TOKEN");

    private final HomeModel model = new HomeModel();

    @Test
    void startsLoading() {
        assertEquals(new HomeModel.Effect.Load(1), model.start());
        assertTrue(model.state().loading());
        assertNull(model.state().account());
    }

    @Test
    void appliesTheResult() {
        model.start();
        model.onLoaded(1, SIGNED_IN);
        assertFalse(model.state().loading());
        assertEquals(SIGNED_IN, model.state().account());
    }

    @Test
    void ignoresRefreshWhileLoading() {
        model.start();
        assertEquals(HomeModel.Effect.NONE, model.update(Action.REFRESH));
        assertEquals(1, model.state().requestId());
    }

    @Test
    void refreshKeepsTheLastResultVisible() {
        model.start();
        model.onLoaded(1, SIGNED_IN);
        assertEquals(new HomeModel.Effect.Load(2), model.update(Action.REFRESH));
        assertTrue(model.state().loading());
        assertEquals(SIGNED_IN, model.state().account());
    }

    @Test
    void dropsStaleResults() {
        model.start();
        model.onLoaded(1, new LookupResult.NoToken());
        model.update(Action.REFRESH);
        model.onLoaded(1, SIGNED_IN);
        assertTrue(model.state().loading(), "a stale result must not end the newer lookup");
        assertEquals(new LookupResult.NoToken(), model.state().account());
    }

    @Test
    void helpTogglesAndEscapeCloses() {
        model.update(Action.TOGGLE_HELP);
        assertTrue(model.state().helpVisible());
        model.update(Action.TOGGLE_HELP);
        assertFalse(model.state().helpVisible());
        model.update(Action.TOGGLE_HELP);
        model.update(Action.CLOSE_OVERLAY);
        assertFalse(model.state().helpVisible());
    }

    @Test
    void quitIsAnEffect() {
        assertEquals(HomeModel.Effect.QUIT, model.update(Action.QUIT));
        assertEquals(HomeModel.Effect.NONE, model.update(Action.NONE));
    }

    @Test
    void scriptedKeySequence() {
        model.start();
        model.onLoaded(1, SIGNED_IN);
        for (char key : new char[] {'?', 'r', 'x'}) {
            model.update(KeyMap.actionFor(dev.tamboui.tui.event.KeyEvent.ofChar(key)));
        }
        assertTrue(model.state().helpVisible());
        assertTrue(model.state().loading());
        assertEquals(2, model.state().requestId());
    }
}
