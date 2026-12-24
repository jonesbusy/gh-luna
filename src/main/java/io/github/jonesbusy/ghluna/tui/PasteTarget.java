package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.layout.Constraint;
import dev.tamboui.layout.Rect;
import dev.tamboui.terminal.Frame;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.element.RenderContext;
import dev.tamboui.toolkit.element.Size;
import dev.tamboui.toolkit.event.EventResult;
import dev.tamboui.toolkit.focus.FocusManager;
import dev.tamboui.tui.event.PasteEvent;
import java.util.function.Consumer;

/**
 * The whole screen, holding the focus to take what the terminal pastes: TamboUI offers a paste to the focused element
 * only, never to a global handler. It answers no key and no click, which go on to the global handler.
 */
final class PasteTarget implements Element {

    private static final String ID = "screen";

    private final Element inner;
    private final Consumer<String> paste;

    private PasteTarget(Element inner, Consumer<String> paste) {
        this.inner = inner;
        this.paste = paste;
    }

    /** {@code inner} with the focus. Called on every frame, as an Esc that nothing answers clears the focus. */
    static PasteTarget focused(Element inner, FocusManager focus, Consumer<String> paste) {
        focus.setFocus(ID);
        return new PasteTarget(inner, paste);
    }

    @Override
    public String id() {
        return ID;
    }

    /** A click on what cannot take the focus would clear it, with no frame after to give it back. */
    @Override
    public boolean isFocusable() {
        return true;
    }

    @Override
    public EventResult handlePasteEvent(PasteEvent event) {
        paste.accept(event.text());
        return EventResult.HANDLED;
    }

    @Override
    public void render(Frame frame, Rect area, RenderContext context) {
        inner.render(frame, area, context);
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
