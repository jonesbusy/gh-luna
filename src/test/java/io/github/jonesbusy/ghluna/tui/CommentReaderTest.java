package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.tui.Action.Command;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Enter on a pull request comment shows it in full in a popup; the arrows scroll it and Esc closes it. */
class CommentReaderTest {

    private static AppModel withLongComment() {
        String body = String.join(
                "\n",
                java.util.stream.IntStream.rangeClosed(1, 60)
                        .mapToObj(index -> "line " + index)
                        .toList());
        return PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(),
                List.of(
                        PullFixtures.comment("dave", "short", "2026-12-12T09:00:00Z"),
                        PullFixtures.comment("erin", body, "2026-12-11T09:00:00Z")),
                List.of()));
    }

    @Test
    void enterOpensTheCommentUnderTheCursor() {
        AppModel model = withLongComment();
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals("erin", model.state().reader().orElseThrow().comment().author());
    }

    @Test
    void arrowsScrollTheCommentAndStopAtItsEnd() {
        AppModel model = withLongComment();
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.MOVE_DOWN, 10, 80, 24);
        assertEquals(1, model.state().reader().orElseThrow().scroll());
        model.update(Command.END, 10, 80, 24);
        assertEquals(
                60 - AppView.readerRows(24),
                model.state().reader().orElseThrow().scroll());
        model.update(Command.MOVE_DOWN, 10, 80, 24);
        assertEquals(
                60 - AppView.readerRows(24),
                model.state().reader().orElseThrow().scroll());
        model.update(Command.HOME, 10, 80, 24);
        assertEquals(0, model.state().reader().orElseThrow().scroll());
    }

    @Test
    void escClosesThePopupAndKeepsThePullRequest() {
        AppModel model = withLongComment();
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().reader().isEmpty());
        assertTrue(model.state().open().work().pull().isPresent());
    }

    @Test
    void theRestOfTheCommentIsOnScreenAfterScrolling() {
        AppModel model = withLongComment();
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.END, 10, 80, 24);
        AppView view = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);
        String frame = Frames.toPlainText(Frames.render(view.render(model.state(), 80, 24), 80, 24));
        assertTrue(frame.contains("line 60"), frame);
    }
}
