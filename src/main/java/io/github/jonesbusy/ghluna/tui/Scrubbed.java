package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.layout.Constraint;
import dev.tamboui.layout.Rect;
import dev.tamboui.terminal.Frame;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.element.RenderContext;
import dev.tamboui.toolkit.element.Size;

/**
 * An element drawn as it is, then {@linkplain TerminalText#scrub scrubbed} of control characters: the whole screen
 * goes through one, so no text from outside reaches the terminal as a control sequence, wherever it entered.
 */
record Scrubbed(Element inner) implements Element {

    @Override
    public void render(Frame frame, Rect area, RenderContext context) {
        inner.render(frame, area, context);
        TerminalText.scrub(frame.buffer(), area);
    }

    @Override
    public Size preferredSize(int availableWidth, int availableHeight, RenderContext context) {
        return inner.preferredSize(availableWidth, availableHeight, context);
    }

    @Override
    public Constraint constraint() {
        return inner.constraint();
    }

    @Override
    public Rect renderedArea() {
        return inner.renderedArea();
    }
}
