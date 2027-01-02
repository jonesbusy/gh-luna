package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import org.junit.jupiter.api.Test;

class TextEditTest {

    @Test
    void backspaceOnAnEmptyLineOrTitleErasesNothing() {
        assertEquals("", Caret.END.erased("").text());
        assertEquals("a", Caret.END.erased("a\uD83D\uDE80").text());
        assertEquals("", TextEdit.of("").backspace().text());
        PullPopup.Title empty = new PullPopup.Title("", "", 0);
        assertEquals(empty, empty.backspace());
        // A cursor inside an emoji moves before it, so Backspace never splits it
        PullPopup.Title rocket = new PullPopup.Title("", "\uD83D\uDE80", 1);
        assertEquals(0, rocket.cursor());
        assertEquals("\uD83D\uDE80", rocket.backspace().text());
    }

    @Test
    void typingInsertsAtTheCursorAndALineBreakSplitsTheLine() {
        TextEdit edit =
                TextEdit.of("hello world").right().right().right().right().right();
        edit = edit.typed(",").newline().typed("dear");
        assertEquals("hello,\ndear world", edit.text());
        assertEquals(1, edit.row());
        assertEquals(4, edit.column());
    }

    @Test
    void pastedTextWithLineBreaksLandsWhereTheCursorIs() {
        TextEdit edit = TextEdit.of("ab").right().typed("1\r\n2\n3");
        assertEquals("a1\n2\n3b", edit.text());
        assertEquals(2, edit.row());
        assertEquals(1, edit.column());
    }

    @Test
    void backspaceAtTheStartOfALineJoinsItToTheLineAbove() {
        TextEdit edit = TextEdit.of("one\ntwo").down(80).home().backspace();
        assertEquals("onetwo", edit.text());
        assertEquals(3, edit.column());
        assertEquals("onetwo", TextEdit.of("one\ntwo").end().delete().text());
    }

    @Test
    void leftAndRightCrossLineEnds() {
        TextEdit edit = TextEdit.of("a\nb").right().right();
        assertEquals(1, edit.row());
        assertEquals(0, edit.column());
        assertEquals(0, edit.left().row());
    }

    @Test
    void upAndDownMoveByScreenRowsInsideAWrappedLine() {
        TextEdit edit = TextEdit.of("abcdefghij\nxy").right().right();
        TextEdit down = edit.down(4);
        assertEquals(0, down.row());
        assertEquals(6, down.column());
        assertEquals(1, down.down(4).down(4).row());
        assertEquals(2, down.down(4).down(4).column(), "clamped to the short line");
        assertEquals(2, down.up(4).column());
    }

    @Test
    void codePointsAreNeverSplit() {
        TextEdit edit = TextEdit.of("a😀b").right().right();
        assertEquals(3, edit.column());
        assertEquals("ab", edit.backspace().text());
    }

    @Test
    void wideCharactersWrapWhole() {
        assertEquals(List.of(0, 2), TextEdit.starts("日本語", 5));
        assertEquals(List.of(0), TextEdit.starts("", 5));
    }

    @Test
    void proseBreaksAfterTheLastSpaceAndALongWordIsSplit() {
        assertEquals(List.of(0, 6), TextEdit.starts("hello world", 8));
        assertEquals(List.of(0, 4, 8), TextEdit.starts("abcdefghij", 4));
    }

    @Test
    void everyKindOfLineEndingIsOneLineBreak() {
        assertEquals("a\nb\nc", TextEdit.of("a\r\nb\rc").text());
    }

    @Test
    void aDescriptionWithOldLineEndingsIsNotChangedByOpeningIt() {
        assertFalse(PullPopup.Body.of("a\rb\r\nc").changed());
    }
}
