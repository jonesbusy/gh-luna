package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.buffer.Cell;
import dev.tamboui.layout.Rect;
import dev.tamboui.terminal.Frame;
import dev.tamboui.toolkit.element.DefaultRenderContext;
import dev.tamboui.toolkit.element.Element;

/** Renders elements without a terminal: for tests and the {@code smoke} command. */
public final class Frames {

    private Frames() {}

    public static Buffer render(Element element, int width, int height) {
        Buffer buffer = Buffer.empty(Rect.of(width, height));
        Frame frame = Frame.forTesting(buffer);
        element.render(frame, frame.area(), DefaultRenderContext.createEmpty());
        return buffer;
    }

    /** The buffer as plain text, one line per row, trailing spaces removed. */
    public static String toPlainText(Buffer buffer) {
        StringBuilder out = new StringBuilder();
        for (int y = 0; y < buffer.height(); y++) {
            StringBuilder line = new StringBuilder();
            for (int x = 0; x < buffer.width(); x++) {
                Cell cell = buffer.get(x, y);
                if (!cell.isContinuation()) {
                    line.append(cell.symbol());
                }
            }
            out.append(line.toString().stripTrailing()).append('\n');
        }
        return out.toString();
    }
}
