package io.github.jonesbusy.ghluna.tui;

import static dev.tamboui.toolkit.Toolkit.text;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.JobLog;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Control characters in text from outside never reach the terminal: not after a zero-width joiner, which TamboUI lets
 * through, not as C1 controls, which it writes as they are, and not as bidirectional overrides.
 */
class TerminalTextTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    /** A joiner then an OSC 52 clipboard write, a joiner then a bell, a C1 CSI, and a right-to-left override. */
    private static final List<String> HOSTILE =
            List.of("osc x‍\u001B]52;c;aGk=\u0007end", "bel y‍\u0007end", "csi z\u009B31mend", "rtl ‮end");

    private static final String TEXT = String.join("\n", HOSTILE);

    @Test
    void cleanRemovesC0ButLineBreaksAndTabsDelC1AndBidirectionalControls() {
        assertEquals("a\nb\tc", TerminalText.clean("a\u0000\u0007\u001B\r\nb\u007F\tc\u0080\u009B\u009F"));
        assertEquals("abc", TerminalText.clean("a‪b‮⁦⁩c"));
        assertEquals("x‍y é ✓", TerminalText.clean("x‍y é ✓"), "a joiner and other text stay");
        String safe = "nothing to remove";
        assertSame(safe, TerminalText.clean(safe));
    }

    @Test
    void escapeSequencesGoWholeBeforeTheControlsLeftWithThem() {
        assertEquals("red plain", TerminalText.withoutEscapes("\u001B[1;31mred\u001B[m plain"));
        assertEquals("ab", TerminalText.withoutEscapes("a\u001B]0;title\u0007b"));
        assertEquals("ab", TerminalText.withoutEscapes("a\u001B]52;c;aGk=\u001B\\b"));
        assertEquals("ab", TerminalText.withoutEscapes("a\u001BPq#0;2\u001B\\b"));
        assertEquals("ab", TerminalText.withoutEscapes("a\u009B2Jb"));
        assertEquals("ab", TerminalText.withoutEscapes("a\u009D0;title\u009Cb"));
        assertEquals("ab", TerminalText.withoutEscapes("a\u001B7\u001B(Bb"));
        assertEquals("a", TerminalText.withoutEscapes("a\u001B]0;cut off"), "an unfinished sequence goes to the end");
        assertEquals("x‍end", TerminalText.withoutEscapes("x‍\u001B]52;c;aGk=\u0007end"));
    }

    @Test
    void logsCommentsFilesAndDiffsAreCleanedWhenTheyAreLaidOut() {
        List<String> texts = new ArrayList<>();
        LogText.parse(new JobLog(HOSTILE, 0, List.of())).forEach(line -> texts.add(line.text()));
        CommentText.layout(TEXT, 80).forEach(row -> texts.add(row.text()));
        CodeView.lines(TEXT, Optional.empty(), Theme.MONO).forEach(line -> texts.add(CodeView.text(line)));
        String patch = "@@ -1,4 +1,4 @@\n"
                + String.join("\n", HOSTILE.stream().map(line -> "+" + line).toList());
        DiffText.layout(List.of(new FileDiff("evil.txt", "", "modified", 4, 4, Optional.of(patch))), 80)
                .rows()
                .forEach(row -> texts.add(row.text()));
        for (String text : texts) {
            assertEquals(TerminalText.clean(text), text);
        }
        assertTrue(texts.contains("osc x\u200Dend"), "the log loses the whole escape sequence: " + texts);
    }

    @Test
    void theScreenScrubsTextThatEnteredWithoutBeingCleaned() {
        Buffer raw = Frames.render(text(HOSTILE.getFirst()), 40, 1);
        assertTrue(controls(raw), "TamboUI alone lets the control after a joiner through");

        Buffer scrubbed = Frames.render(new Scrubbed(text(HOSTILE.getFirst())), 40, 1);
        assertClean(scrubbed);
    }

    @Test
    void aJobLogSendsNoControlToTheTerminal() {
        AppModel model = ActionsTest.onRun();
        Effect.LoadJobLog load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN, 10, 80, 24));
        model.onJobLog(load.requestId(), LogText.clean(new JobLog(HOSTILE, 0, List.of())));
        assertSafeOnScreen(model);
    }

    @Test
    void aCommentSendsNoControlToTheTerminal() {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(),
                List.of(PullFixtures.comment("mallory", String.join("\n\n", HOSTILE), "2026-12-12T09:00:00Z")),
                List.of()));
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals("mallory", model.state().reader().orElseThrow().comment().author());
        assertSafeOnScreen(model);
    }

    @Test
    void aFileSendsNoControlToTheTerminal() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), List.of("notes.txt"));
        Effect.ReadFile read = assertInstanceOf(Effect.ReadFile.class, model.update(Command.OPEN));
        model.onFile(read.requestId(), TEXT);
        assertSafeOnScreen(model);
    }

    @Test
    void aDiffSendsNoControlToTheTerminal() {
        String patch = "@@ -1,4 +1,4 @@\n"
                + String.join("\n", HOSTILE.stream().map(line -> "+" + line).toList());
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = assertInstanceOf(Effect.LoadDiff.class, model.update(Command.VIEW_DIFF));
        model.onDiff(load.requestId(), List.of(new FileDiff("evil.txt", "", "modified", 4, 4, Optional.of(patch))));
        assertSafeOnScreen(model);
    }

    /** Every hostile line shows its words on screen, and no cell holds a control character. */
    private static void assertSafeOnScreen(AppModel model) {
        Buffer buffer = Frames.render(VIEW.render(model.state(), 100, 30), 100, 30);
        String frame = Frames.toPlainText(buffer);
        for (String marker : List.of("osc x", "bel y", "csi z", "rtl ")) {
            assertTrue(frame.contains(marker), marker + " is not on screen:\n" + frame);
        }
        assertClean(buffer);
    }

    private static void assertClean(Buffer buffer) {
        assertTrue(!controls(buffer), "a control character reached a cell:\n" + Frames.toPlainText(buffer));
    }

    private static boolean controls(Buffer buffer) {
        for (int y = 0; y < buffer.height(); y++) {
            for (int x = 0; x < buffer.width(); x++) {
                String symbol = buffer.get(x, y).symbol();
                for (int i = 0; i < symbol.length(); i++) {
                    char c = symbol.charAt(i);
                    if (TerminalText.unsafe(c) || c == '\n' || c == '\t') {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
