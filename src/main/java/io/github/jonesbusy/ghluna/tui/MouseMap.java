package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.style.Style;
import dev.tamboui.text.Line;
import dev.tamboui.tui.event.MouseButton;
import dev.tamboui.tui.event.MouseEvent;
import dev.tamboui.tui.event.MouseEventKind;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Maps mouse events to {@link Action}s, as {@link KeyMap} does for keys. The view marks what can be clicked (tabs,
 * list rows, links) with a {@link Click} in the style of its cells; a click reads the mark under the pointer in the
 * frame on screen. The wheel moves the selection as the arrow keys do, except over a tile marked with a {@link Wheel},
 * whose own text it scrolls.
 */
public final class MouseMap {

    /** The action a click on a cell starts. Kept in the cell's style, never written to the terminal. */
    public record Click(Action action) {}

    /** Marks a tile whose own text the wheel scrolls, rather than moving the selection. */
    public record Wheel() {}

    /** Rows the wheel scrolls a text in a tile by, per notch. */
    static final int WHEEL_ROWS = 3;

    private MouseMap() {}

    /** The style, marked so a click on it starts {@code action}. */
    static Style clicking(Style style, Action action) {
        return style.withExtension(Click.class, new Click(action));
    }

    /** The style, marked so the wheel over it scrolls the README tile. */
    static Style wheeling(Style style) {
        return style.withExtension(Wheel.class, new Wheel());
    }

    /** A list row a click selects and opens. */
    static Line picking(Line row, Optional<Dashboard.Group> tile, int index) {
        return row.patchStyle(clicking(Style.EMPTY, new Action.Pick(tile, index)));
    }

    /**
     * @param screen the frame on screen, as the view rendered it
     * @param overlay whether the help or a dialog covers the screen: clicks then do nothing, the wheel still moves
     */
    public static Action actionFor(MouseEvent event, Buffer screen, boolean overlay) {
        return actionFor(event, () -> screen, overlay);
    }

    /** As above, drawing the frame only for an event that reads it: a release or a wheel over a popup does not. */
    public static Action actionFor(MouseEvent event, Supplier<Buffer> frame, boolean overlay) {
        if (event.kind() == MouseEventKind.SCROLL_UP || event.kind() == MouseEventKind.SCROLL_DOWN) {
            boolean up = event.kind() == MouseEventKind.SCROLL_UP;
            if (!overlay && over(event, frame.get(), Wheel.class)) {
                return new Action.ScrollReadme(up ? -WHEEL_ROWS : WHEEL_ROWS);
            }
            return up ? Command.MOVE_UP : Command.MOVE_DOWN;
        }
        // The middle button pastes the primary selection, as X11 and Wayland do: the model takes it in an editor only,
        // which is a dialog
        if (event.kind() == MouseEventKind.PRESS && event.button() == MouseButton.MIDDLE) {
            return Command.PASTE_SELECTION;
        }
        if (overlay || event.kind() != MouseEventKind.PRESS || event.button() != MouseButton.LEFT) {
            return Command.NONE;
        }
        Buffer screen = frame.get();
        if (!inside(event, screen)) {
            return Command.NONE;
        }
        return screen.get(event.x(), event.y())
                .style()
                .extension(Click.class)
                .map(Click::action)
                .orElse(Command.NONE);
    }

    private static boolean over(MouseEvent event, Buffer screen, Class<?> mark) {
        return inside(event, screen)
                && screen.get(event.x(), event.y()).style().extension(mark).isPresent();
    }

    private static boolean inside(MouseEvent event, Buffer screen) {
        return event.x() >= 0 && event.y() >= 0 && event.x() < screen.width() && event.y() < screen.height();
    }
}
