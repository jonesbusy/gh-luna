package io.github.jonesbusy.ghluna.tui;

import static dev.tamboui.toolkit.Toolkit.text;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FramesTest {

    @Test
    void plainTextHasOneLinePerRowWithoutTrailingSpaces() {
        String frame = Frames.toPlainText(Frames.render(text("hi"), 10, 2));
        assertEquals("hi\n\n", frame);
    }

    @Test
    void wideCharactersAreNotDuplicated() {
        // CJK characters take two cells; the continuation cell must not be printed
        String frame = Frames.toPlainText(Frames.render(text("山田"), 10, 1));
        assertEquals("山田\n", frame);
    }
}
