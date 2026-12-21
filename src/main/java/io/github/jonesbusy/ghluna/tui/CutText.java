package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.layout.Rect;
import dev.tamboui.terminal.Frame;
import dev.tamboui.text.CharWidth;
import dev.tamboui.text.Line;
import dev.tamboui.text.Span;
import dev.tamboui.text.Text;
import dev.tamboui.toolkit.element.RenderContext;
import dev.tamboui.toolkit.element.Size;
import dev.tamboui.toolkit.element.StyledElement;
import dev.tamboui.widgets.paragraph.Paragraph;
import java.util.ArrayList;
import java.util.List;

/**
 * Lines cut to the width they get, with an ellipsis, each part in its own colour. TamboUI's ellipsis turns a cut line
 * into one span in the style of its first one, so a row whose title runs long took the colour of its marker.
 */
final class CutText extends StyledElement<CutText> {

    private static final String ELLIPSIS = "...";

    private final List<Line> lines;

    CutText(Text text) {
        this.lines = List.copyOf(text.lines());
    }

    /** {@code line} as it fits in {@code width} columns: whole, or cut with an ellipsis in the style of the last part. */
    static Line cut(Line line, int width) {
        if (line.width() <= width) {
            return line;
        }
        if (width <= ELLIPSIS.length()) {
            return CodeView.slice(line, 0, width);
        }
        Line kept = CodeView.slice(line, 0, width - ELLIPSIS.length());
        List<Span> spans = new ArrayList<>(kept.spans());
        Span last = spans.isEmpty() ? line.spans().getFirst() : spans.getLast();
        spans.add(Span.styled(ELLIPSIS, last.style()));
        // A wide character left out at the edge leaves a column, which the ellipsis would not fill
        int gap = width - CharWidth.of(CodeView.text(kept)) - ELLIPSIS.length();
        if (gap > 0) {
            spans.add(spans.size() - 1, Span.styled(" ".repeat(gap), last.style()));
        }
        return Line.from(spans);
    }

    @Override
    public Size preferredSize(int availableWidth, int availableHeight, RenderContext context) {
        int width = lines.stream().mapToInt(Line::width).max().orElse(0);
        return Size.of(width, lines.size());
    }

    @Override
    protected void renderContent(Frame frame, Rect area, RenderContext context) {
        if (lines.isEmpty()) {
            return;
        }
        Line[] fitted = lines.stream().map(line -> cut(line, area.width())).toArray(Line[]::new);
        frame.renderWidget(
                Paragraph.builder()
                        .text(Text.from(fitted))
                        .style(context.currentStyle())
                        .build(),
                area);
    }
}
