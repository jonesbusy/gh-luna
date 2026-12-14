package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.RepoCatalog.Entry;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * State transitions of the screen. Pure: no I/O, no threads. Side effects are returned as {@link Effect}s for the app
 * loop to run, and results come back through {@link #onLocals} and {@link #onRemote}.
 */
public final class AppModel {

    /** Where the screen starts. */
    public record Startup(
            Path root, Optional<LocalClone> enclosing, Optional<RepoRef> requested, boolean forcePicker) {}

    /** What the app loop must do after a transition. */
    public sealed interface Effect {
        Effect NONE = new Nothing();
        Effect QUIT = new Quit();

        record Nothing() implements Effect {}

        record Quit() implements Effect {}

        /** Scan {@code root} for clones and ask GitHub; report back with the same request id. */
        record Load(long requestId, Path root) implements Effect {}
    }

    private AppState state;

    public AppModel(Startup startup) {
        Optional<RepoRef> current = startup.enclosing().map(LocalClone::repo);
        PickerState picker = PickerState.initial(startup.root(), current);
        if (startup.requested().isPresent()) {
            RepoRef requested = startup.requested().get();
            Optional<Path> path = startup.enclosing()
                    .filter(clone -> clone.repo().equals(requested))
                    .map(LocalClone::path);
            state = new AppState(Screen.REPOSITORY, new OpenRepo(requested, path), picker, false);
        } else if (startup.enclosing().isPresent() && !startup.forcePicker()) {
            LocalClone clone = startup.enclosing().get();
            state = new AppState(
                    Screen.REPOSITORY, new OpenRepo(clone.repo(), Optional.of(clone.path())), picker, false);
        } else {
            state = new AppState(Screen.PICKER, null, picker, false);
        }
    }

    public AppState state() {
        return state;
    }

    /** First load when the screen opens. */
    public Effect start() {
        return load();
    }

    public Effect update(Action action) {
        return switch (action) {
            case Command command -> command(command);
            case Action.Type typed -> {
                if (state.picker().filtering()) {
                    PickerState picker = state.picker();
                    String filter = picker.filter() + new String(Character.toChars(typed.codePoint()));
                    setPicker(new PickerState(
                            picker.root(),
                            picker.requestId(),
                            picker.scanned(),
                            picker.locals(),
                            picker.current(),
                            picker.remote(),
                            filter,
                            true,
                            0));
                }
                yield Effect.NONE;
            }
        };
    }

    private Effect command(Command command) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case REFRESH -> load();
            case TOGGLE_HELP -> {
                state = withHelp(!state.helpVisible());
                yield Effect.NONE;
            }
            case CLOSE_OVERLAY -> {
                closeOverlay();
                yield Effect.NONE;
            }
            case MOVE_UP -> {
                moveCursor(-1);
                yield Effect.NONE;
            }
            case MOVE_DOWN -> {
                moveCursor(1);
                yield Effect.NONE;
            }
            case OPEN -> {
                open();
                yield Effect.NONE;
            }
            case START_FILTER -> {
                if (state.screen() == Screen.PICKER) {
                    PickerState picker = state.picker();
                    setPicker(withFilter(picker, picker.filter(), true, 0));
                }
                yield Effect.NONE;
            }
            case BACKSPACE -> {
                PickerState picker = state.picker();
                if (picker.filtering() && !picker.filter().isEmpty()) {
                    String filter = picker.filter();
                    int last = filter.offsetByCodePoints(filter.length(), -1);
                    setPicker(withFilter(picker, filter.substring(0, last), true, 0));
                }
                yield Effect.NONE;
            }
            case SHOW_PICKER -> {
                if (state.screen() == Screen.REPOSITORY) {
                    state = new AppState(Screen.PICKER, state.open(), state.picker(), state.helpVisible());
                }
                yield Effect.NONE;
            }
            case NONE -> Effect.NONE;
        };
    }

    /** Applies a scan result, unless a newer load replaced it. */
    public void onLocals(long requestId, List<LocalClone> locals) {
        PickerState picker = state.picker();
        if (requestId == picker.requestId()) {
            setPicker(new PickerState(
                    picker.root(),
                    picker.requestId(),
                    true,
                    locals,
                    picker.current(),
                    picker.remote(),
                    picker.filter(),
                    picker.filtering(),
                    picker.cursor()));
        }
    }

    /** Applies GitHub's answer, unless a newer load replaced it. */
    public void onRemote(long requestId, RepoListing listing) {
        PickerState picker = state.picker();
        if (requestId == picker.requestId()) {
            setPicker(new PickerState(
                    picker.root(),
                    picker.requestId(),
                    picker.scanned(),
                    picker.locals(),
                    picker.current(),
                    Optional.of(listing),
                    picker.filter(),
                    picker.filtering(),
                    picker.cursor()));
        }
    }

    private Effect load() {
        PickerState picker = state.picker();
        // Keep the previous scan on screen while the new one runs; the remote list goes back to "loading"
        setPicker(new PickerState(
                picker.root(),
                picker.requestId() + 1,
                false,
                picker.locals(),
                picker.current(),
                Optional.empty(),
                picker.filter(),
                picker.filtering(),
                picker.cursor()));
        return new Effect.Load(state.picker().requestId(), state.picker().root());
    }

    private void open() {
        if (state.screen() != Screen.PICKER) {
            return;
        }
        Optional<Entry> selected = state.picker().selected();
        if (selected.isEmpty()) {
            return;
        }
        Entry entry = selected.get();
        PickerState picker = state.picker();
        state = new AppState(
                Screen.REPOSITORY,
                new OpenRepo(entry.repo(), entry.path()),
                withFilter(picker, picker.filter(), false, picker.clampedCursor()),
                false);
    }

    private void moveCursor(int delta) {
        if (state.screen() != Screen.PICKER) {
            return;
        }
        PickerState picker = state.picker();
        int size = picker.visible().size();
        if (size == 0) {
            return;
        }
        int next = Math.min(Math.max(picker.clampedCursor() + delta, 0), size - 1);
        setPicker(withFilter(picker, picker.filter(), picker.filtering(), next));
    }

    private void closeOverlay() {
        if (state.helpVisible()) {
            state = withHelp(false);
            return;
        }
        PickerState picker = state.picker();
        if (picker.filtering() || !picker.filter().isEmpty()) {
            setPicker(withFilter(picker, "", false, 0));
            return;
        }
        if (state.screen() == Screen.REPOSITORY) {
            state = new AppState(Screen.PICKER, state.open(), picker, false);
        }
    }

    private AppState withHelp(boolean visible) {
        return new AppState(state.screen(), state.open(), state.picker(), visible);
    }

    private void setPicker(PickerState picker) {
        state = new AppState(state.screen(), state.open(), picker, state.helpVisible());
    }

    private static PickerState withFilter(PickerState picker, String filter, boolean filtering, int cursor) {
        return new PickerState(
                picker.root(),
                picker.requestId(),
                picker.scanned(),
                picker.locals(),
                picker.current(),
                picker.remote(),
                filter,
                filtering,
                cursor);
    }
}
