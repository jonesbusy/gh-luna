package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.style.Modifier;
import dev.tamboui.style.Style;
import dev.tamboui.text.Line;
import dev.tamboui.text.Span;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CodeViewTest {

    @Test
    void theLanguageComesFromTheFileName() {
        assertEquals(Optional.of("java"), CodeView.language("src/main/java/App.java"));
        assertEquals(Optional.of("yaml"), CodeView.language(".github/workflows/ci.yml"));
        assertEquals(Optional.of("bash"), CodeView.language("mvnw"));
        assertEquals(Optional.empty(), CodeView.language("LICENSE"));
    }

    @Test
    void aKnownLanguageIsColouredLineByLine() {
        List<Line> lines = CodeView.lines("class App {\n  int x = 1;\n}\n", Optional.of("java"), Theme.RGB);
        assertEquals(3, lines.size());
        Span keyword = lines.getFirst().spans().getFirst();
        assertEquals("class", keyword.content());
        assertNotEquals(Style.EMPTY, keyword.style());
    }

    @Test
    void anUnknownLanguageReadsAsPlainText() {
        List<Line> lines = CodeView.lines("MIT License\n\tCopyright", Optional.empty(), Theme.RGB);
        assertEquals(
                List.of("MIT License", "    Copyright"),
                lines.stream().map(CodeView::text).toList());
    }

    @Test
    void aSliceKeepsTheColumnsInViewAndTheirColours() {
        Line line = Line.from(Span.raw("abc"), Span.styled("defgh", Style.EMPTY.bold()));
        Line slice = CodeView.slice(line, 2, 4);
        assertEquals("cdef", CodeView.text(slice));
        assertTrue(slice.spans().get(1).style().addModifiers().contains(Modifier.BOLD));
        assertEquals("", CodeView.text(CodeView.slice(line, 20, 4)));
    }

    @Test
    void theTextOnScreenIsColouredOnce() {
        String text = "int x = 1;\r\n";
        List<Line> lines = CodeView.lines(text, Optional.of("java"), Theme.RGB);
        assertSame(lines, CodeView.lines(text, Optional.of("java"), Theme.RGB));
        assertNotSame(lines, CodeView.lines(text, Optional.of("java"), Theme.MONO));
    }
}
