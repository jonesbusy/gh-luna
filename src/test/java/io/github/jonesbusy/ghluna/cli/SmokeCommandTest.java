package io.github.jonesbusy.ghluna.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SmokeCommandTest {

    @Test
    void frameContainsEveryExpectedText() {
        String frame = SmokeCommand.render();
        for (String expected : SmokeCommand.EXPECTED) {
            assertTrue(frame.contains(expected), expected + "\n" + frame);
        }
    }

    @Test
    void frameHasTheRequestedSize() {
        String[] lines = SmokeCommand.render().split("\n", -1);
        // One line per row, plus the empty string after the last newline
        assertEquals(SmokeCommand.HEIGHT + 1, lines.length);
        for (String line : lines) {
            assertTrue(line.codePointCount(0, line.length()) <= SmokeCommand.WIDTH, line);
        }
    }
}
