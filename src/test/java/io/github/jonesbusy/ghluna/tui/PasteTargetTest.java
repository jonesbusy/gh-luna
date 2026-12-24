package io.github.jonesbusy.ghluna.tui;

import static dev.tamboui.toolkit.Toolkit.text;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.layout.Rect;
import dev.tamboui.toolkit.element.ElementRegistry;
import dev.tamboui.toolkit.event.EventResult;
import dev.tamboui.toolkit.event.EventRouter;
import dev.tamboui.toolkit.focus.FocusManager;
import dev.tamboui.tui.event.Event;
import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.event.KeyEvent;
import dev.tamboui.tui.event.MouseButton;
import dev.tamboui.tui.event.MouseEvent;
import dev.tamboui.tui.event.PasteEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the terminal pastes reaches the screen through TamboUI's own routing, which skips the global handlers. */
class PasteTargetTest {

    private final FocusManager focus = new FocusManager();
    private final EventRouter router = new EventRouter(focus, new ElementRegistry());
    private final List<String> pasted = new ArrayList<>();
    private final List<Event> global = new ArrayList<>();

    @BeforeEach
    void firstFrame() {
        router.addGlobalHandler(event -> {
            global.add(event);
            return EventResult.UNHANDLED;
        });
        frame();
    }

    /** What TamboUI's runner does with the root of each frame. */
    private void frame() {
        focus.clearFocusables();
        router.clear();
        router.registerElement(PasteTarget.focused(text("screen"), focus, pasted::add), new Rect(0, 0, 80, 24));
    }

    @Test
    void aPasteFromTheTerminalReachesTheScreen() {
        assertTrue(router.route(new PasteEvent("one\ntwo")).isHandled());
        assertEquals(List.of("one\ntwo"), pasted);
    }

    @Test
    void aPasteStillArrivesAfterAClickThatNothingAnswers() {
        // No frame in between: the runner draws one only for an event that was handled
        router.route(MouseEvent.press(MouseButton.LEFT, 5, 5));
        router.route(new PasteEvent("text"));
        assertEquals(List.of("text"), pasted);
    }

    @Test
    void aPasteStillArrivesAfterAnEscThatNothingAnswers() {
        if (router.route(KeyEvent.ofKey(KeyCode.ESCAPE)).isHandled()) {
            frame();
        }
        router.route(new PasteEvent("text"));
        assertEquals(List.of("text"), pasted);
    }

    @Test
    void keysAndClicksStillReachTheGlobalHandler() {
        KeyEvent key = KeyEvent.ofChar('n');
        MouseEvent click = MouseEvent.press(MouseButton.LEFT, 5, 5);
        router.route(key);
        router.route(click);
        assertEquals(List.of(key, click), global);
    }
}
