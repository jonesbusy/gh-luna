package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.style.Style;
import dev.tamboui.text.Line;
import dev.tamboui.tui.event.MouseButton;
import dev.tamboui.tui.event.MouseEvent;
import dev.tamboui.tui.event.MouseEventKind;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import java.util.Optional;

/**
 * Maps mouse events to {@link Action}s, as {@link KeyMap} does for keys. The view marks what can be clicked (tabs,
 * list rows, links) with a {@link Click} in the style of its cells; a click reads the mark under the pointer in the
 * frame on screen. The wheel moves the selection as the arrow keys do.
 */
public final class MouseMap {

    /** The action a click on a cell starts. Kept in the cell's style, never written to the terminal. */
    public record Click(Action action) {}

    private MouseMap() {}

    /** The style, marked so a click on it starts {@code action}. */
    static Style clicking(Style style, Action action) {
        return style.withExtension(Click.class, new Click(action));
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
        if (event.kind() == MouseEventKind.SCROLL_UP) {
            return Command.MOVE_UP;
        }
        if (event.kind() == MouseEventKind.SCROLL_DOWN) {
            return Command.MOVE_DOWN;
        }
        if (overlay || event.kind() != MouseEventKind.PRESS || event.button() != MouseButton.LEFT) {
            return Command.NONE;
        }
        if (event.x() < 0 || event.y() < 0 || event.x() >= screen.width() || event.y() >= screen.height()) {
            return Command.NONE;
        }
        return screen.get(event.x(), event.y())
                .style()
                .extension(Click.class)
                .map(Click::action)
                .orElse(Command.NONE);
    }
}
