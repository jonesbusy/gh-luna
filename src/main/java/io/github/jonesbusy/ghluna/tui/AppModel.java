package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.RepoCatalog.Entry;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import io.github.jonesbusy.ghluna.tui.PickerState.Context;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * State transitions of the screen. Pure: no I/O, no threads. Side effects are returned as {@link Effect}s for the app
 * loop to run, and results come back through {@link #onLocals}, {@link #onOwners} and {@link #onRemote}.
 */
public final class AppModel {

    /** Rows moved by Page Up and Page Down when the caller does not say how many fit on screen. */
    public static final int DEFAULT_PAGE_ROWS = 10;

    /** Where the screen starts. */
    public record Startup(
            Path root, Optional<LocalClone> enclosing, Optional<RepoRef> requested, boolean forcePicker) {}

    /** What the app loop must do after a transition. */
    public sealed interface Effect {
        Effect NONE = new Nothing();
        Effect QUIT = new Quit();

        record Nothing() implements Effect {}

        record Quit() implements Effect {}

        /**
         * Scan {@code root} for clones, list the owners, then list {@code scope}. Report each result back with the
         * same request id.
         */
        record Load(long requestId, Path root, RepoScope scope) implements Effect {}
    }

    private AppState state;

    public AppModel(Startup startup) {
        Optional<RepoRef> current = startup.enclosing().map(LocalClone::repo);
        PickerState picker = PickerState.initial(startup.root(), current, new RepoScope.Personal());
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
        return update(action, DEFAULT_PAGE_ROWS);
    }

    /** @param pageRows rows that fit on one screen page, for Page Up and Page Down */
    public Effect update(Action action, int pageRows) {
        return switch (action) {
            case Command command -> command(command, Math.max(1, pageRows));
            case Action.Type typed -> type(typed.codePoint());
        };
    }

    private Effect command(Command command, int pageRows) {
        return switch (command) {
            case QUIT -> Effect.QUIT;
            case REFRESH -> load();
            case TOGGLE_HELP -> {
                state = withHelp(!state.helpVisible());
                yield Effect.NONE;
            }
            case CLOSE_OVERLAY -> closeOverlay();
            case MOVE_UP -> move(-1);
            case MOVE_DOWN -> move(1);
            case PAGE_UP -> move(-pageRows);
            case PAGE_DOWN -> move(pageRows);
            case HOME -> {
                if (state.screen() == Screen.PICKER && !state.picker().context().open()) {
                    setPicker(state.picker().withCursor(0));
                }
                yield Effect.NONE;
            }
            case END -> {
                if (state.screen() == Screen.PICKER && !state.picker().context().open()) {
                    setPicker(state.picker().withCursor(Integer.MAX_VALUE));
                }
                yield Effect.NONE;
            }
            case OPEN -> open();
            case START_FILTER -> {
                if (state.screen() == Screen.PICKER && !state.picker().context().open()) {
                    PickerState picker = state.picker();
                    setPicker(picker.withFilter(picker.filter(), true, 0));
                }
                yield Effect.NONE;
            }
            case BACKSPACE -> backspace();
            case SHOW_PICKER -> {
                if (state.screen() == Screen.REPOSITORY) {
                    state = new AppState(Screen.PICKER, state.open(), state.picker(), state.helpVisible());
                }
                yield Effect.NONE;
            }
            case FOLD -> fold(true);
            case UNFOLD -> fold(false);
            case CHANGE_SCOPE -> {
                if (state.screen() == Screen.PICKER && !state.picker().context().open()) {
                    PickerState picker = state.picker();
                    int index = picker.options().indexOf(picker.scope());
                    setPicker(picker.withContext(new Context(true, Math.max(index, 0), "", "", false)));
                }
                yield Effect.NONE;
            }
            case NONE -> Effect.NONE;
        };
    }

    private Effect type(int codePoint) {
        PickerState picker = state.picker();
        String text = new String(Character.toChars(codePoint));
        if (picker.context().open()) {
            if (isLoginCharacter(codePoint)) {
                Context context = picker.context();
                setPicker(picker.withContext(new Context(true, context.cursor(), context.slug() + text, "", false)));
            }
        } else if (picker.filtering()) {
            setPicker(picker.withFilter(picker.filter() + text, true, 0));
        }
        return Effect.NONE;
    }

    /** Applies a scan result, unless a newer load replaced it. */
    public void onLocals(long requestId, List<LocalClone> locals) {
        PickerState picker = state.picker();
        if (requestId == picker.requestId()) {
            setPicker(picker.withLocals(locals));
        }
    }

    /** Applies the owner list, unless a newer load replaced it. Failures are shown by the remote list instead. */
    public void onOwners(long requestId, RepoListing listing) {
        PickerState picker = state.picker();
        if (requestId == picker.requestId() && listing instanceof RepoListing.Owners owners) {
            setPicker(picker.withOwners(owners));
        }
    }

    /** Applies GitHub's answer, unless a newer load replaced it. */
    public void onRemote(long requestId, RepoListing listing) {
        PickerState picker = state.picker();
        if (requestId == picker.requestId()) {
            setPicker(picker.withRemote(listing));
        }
    }

    private Effect load() {
        PickerState picker = state.picker().withLoad(state.picker().requestId() + 1);
        setPicker(picker);
        return new Effect.Load(picker.requestId(), picker.root(), picker.scope());
    }

    /** Changes the scope and loads it. The filter is cleared: it was typed for the old scope. */
    private Effect changeScope(RepoScope scope) {
        PickerState picker = state.picker().withScope(scope).withContext(Context.closed());
        setPicker(picker.withFilter("", false, 0));
        return load();
    }

    /** Enter in the scope dialog: confirm the warning, load a typed login, or load the highlighted option. */
    private Effect chooseInContext() {
        PickerState picker = state.picker();
        Context context = picker.context();
        if (context.confirmEverything()) {
            return changeScope(new RepoScope.Everything());
        }
        if (!context.slug().isEmpty()) {
            if (RepoRef.parse(context.slug() + "/x").isEmpty()) {
                setPicker(picker.withContext(
                        new Context(true, context.cursor(), context.slug(), "Not a valid login", false)));
                return Effect.NONE;
            }
            return changeScope(new RepoScope.Owner(context.slug()));
        }
        List<RepoScope> options = picker.options();
        RepoScope chosen = options.get(Math.min(Math.max(context.cursor(), 0), options.size() - 1));
        if (chosen instanceof RepoScope.Everything) {
            setPicker(picker.withContext(new Context(true, context.cursor(), "", "", true)));
            return Effect.NONE;
        }
        return changeScope(chosen);
    }

    /**
     * Folds or unfolds a group. On a repository, folding moves the cursor to its group heading, so the repository
     * disappears under a heading that stays put. On a heading, the cursor stays where it is.
     */
    private Effect fold(boolean folding) {
        if (state.screen() != Screen.PICKER || state.picker().context().open()) {
            return Effect.NONE;
        }
        PickerState picker = state.picker();
        Optional<PickerState.Row> row = picker.cursorRow();
        if (row.isEmpty()) {
            return Effect.NONE;
        }
        String group = switch (row.get()) {
            case PickerState.Row.Header header -> header.group();
            case PickerState.Row.Item item -> item.entry().group();
        };
        if (!folding && !(row.get() instanceof PickerState.Row.Header header && header.folded())) {
            return Effect.NONE;
        }
        Set<String> folded = new HashSet<>(picker.folded());
        if (folding) {
            folded.add(group);
        } else {
            folded.remove(group);
        }
        PickerState next = picker.withFolded(folded);
        int cursor =
                row.get() instanceof PickerState.Row.Item && folding ? next.headerIndex(group) : picker.clampedCursor();
        setPicker(next.withCursor(cursor));
        return Effect.NONE;
    }

    private Effect move(int delta) {
        if (state.screen() != Screen.PICKER) {
            return Effect.NONE;
        }
        PickerState picker = state.picker();
        if (picker.context().open()) {
            Context context = picker.context();
            int last = picker.options().size() - 1;
            int next = Math.min(Math.max(context.cursor() + delta, 0), last);
            setPicker(picker.withContext(new Context(true, next, context.slug(), "", false)));
            return Effect.NONE;
        }
        int size = picker.rows().size();
        if (size == 0) {
            return Effect.NONE;
        }
        int next = Math.min(Math.max(picker.clampedCursor() + delta, 0), size - 1);
        setPicker(picker.withCursor(next));
        return Effect.NONE;
    }

    private Effect open() {
        if (state.screen() != Screen.PICKER) {
            return Effect.NONE;
        }
        PickerState picker = state.picker();
        if (picker.context().open()) {
            return chooseInContext();
        }
        if (picker.cursorRow().filter(PickerState.Row.Header.class::isInstance).isPresent()) {
            PickerState.Row.Header header =
                    (PickerState.Row.Header) picker.cursorRow().get();
            return fold(!header.folded());
        }
        Optional<Entry> selected = picker.selected();
        if (selected.isEmpty()) {
            return Effect.NONE;
        }
        Entry entry = selected.get();
        state = new AppState(
                Screen.REPOSITORY,
                new OpenRepo(entry.repo(), entry.path()),
                picker.withFilter(picker.filter(), false, picker.clampedCursor()),
                false);
        return Effect.NONE;
    }

    private Effect backspace() {
        PickerState picker = state.picker();
        if (picker.context().open()) {
            Context context = picker.context();
            if (!context.slug().isEmpty()) {
                String slug = context.slug();
                slug = slug.substring(0, slug.offsetByCodePoints(slug.length(), -1));
                setPicker(picker.withContext(new Context(true, context.cursor(), slug, "", false)));
            }
        } else if (picker.filtering() && !picker.filter().isEmpty()) {
            String filter = picker.filter();
            int last = filter.offsetByCodePoints(filter.length(), -1);
            setPicker(picker.withFilter(filter.substring(0, last), true, 0));
        }
        return Effect.NONE;
    }

    private Effect closeOverlay() {
        if (state.helpVisible()) {
            state = withHelp(false);
            return Effect.NONE;
        }
        PickerState picker = state.picker();
        if (picker.context().open()) {
            Context context = picker.context();
            if (context.confirmEverything()) {
                setPicker(picker.withContext(new Context(true, context.cursor(), "", "", false)));
            } else if (!context.slug().isEmpty() || !context.error().isEmpty()) {
                setPicker(picker.withContext(new Context(true, context.cursor(), "", "", false)));
            } else {
                setPicker(picker.withContext(Context.closed()));
            }
            return Effect.NONE;
        }
        if (picker.filtering() || !picker.filter().isEmpty()) {
            setPicker(picker.withFilter("", false, 0));
            return Effect.NONE;
        }
        if (state.screen() == Screen.REPOSITORY) {
            state = new AppState(Screen.PICKER, state.open(), picker, false);
        }
        return Effect.NONE;
    }

    /** Logins contain letters, digits, dots, dashes and underscores. */
    static boolean isLoginCharacter(int codePoint) {
        return (codePoint >= 'a' && codePoint <= 'z')
                || (codePoint >= 'A' && codePoint <= 'Z')
                || (codePoint >= '0' && codePoint <= '9')
                || codePoint == '-'
                || codePoint == '.'
                || codePoint == '_';
    }

    private AppState withHelp(boolean visible) {
        return new AppState(state.screen(), state.open(), state.picker(), visible);
    }

    private void setPicker(PickerState picker) {
        state = new AppState(state.screen(), state.open(), picker, state.helpVisible());
    }
}
