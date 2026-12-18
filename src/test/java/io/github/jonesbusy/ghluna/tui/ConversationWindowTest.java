package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.tamboui.text.Line;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ConversationWindowTest {

    private static final List<Line> LINES =
            IntStream.range(0, 20).mapToObj(String::valueOf).map(Line::from).toList();

    private static List<String> shown(List<Integer> heads, int start, int end, int room) {
        return AppView.entryWindow(LINES, heads, start, end, room).stream()
                .map(line -> line.spans().getFirst().content())
                .toList();
    }

    @Test
    void keepsTheSelectedEntryWhole() {
        List<String> shown = shown(List.of(0, 6, 12), 12, 20, 8);
        assertEquals(List.of("12", "13", "14", "15", "16", "17", "18", "19"), shown);
    }

    @Test
    void beginsOnAnEntryHeadingWhenTheSelectedEntryStillFits() {
        // Centred, the window would begin at line 4, inside the first entry: it begins at its heading instead
        List<String> shown = shown(List.of(0, 6, 9, 16), 6, 9, 9);
        assertEquals("0", shown.getFirst());
        assertEquals(9, shown.size());
    }

    @Test
    void movesForwardToAHeadingWhenGoingBackWouldLoseTheSelectedEntry() {
        List<String> shown = shown(List.of(0, 10, 14), 14, 18, 6);
        assertEquals("14", shown.getFirst());
    }

    @Test
    void neverStartsPastTheSelectedEntry() {
        List<String> shown = shown(List.of(0), 0, 20, 5);
        assertEquals(List.of("0", "1", "2", "3", "4"), shown);
    }
}
