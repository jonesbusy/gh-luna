package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ProfileClient.Contributions;
import io.github.jonesbusy.ghluna.github.ProfileClient.Profile;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

final class ProfileModel {
    static final String READING = "Reading profile…";

    record Destination(String name, AppState.Screen screen) {}

    record Step(AppState state, Page page, AppState.Screen destination) {}

    private final Deque<Step> trail = new ArrayDeque<>();

    void leave(AppState state, AppState.Screen destination) {
        if (trail.size() == 16) trail.removeFirst();
        trail.addLast(new Step(state, page, destination));
        page = null;
    }

    boolean returnsFrom(AppState.Screen screen) {
        return !trail.isEmpty() && trail.getLast().destination() == screen;
    }

    String back() {
        return trail.isEmpty() ? "" : trail.getLast().page().login();
    }

    AppState restore() {
        var step = trail.removeLast();
        page = step.page();
        return step.state();
    }

    record Page(long id, String login, Profile data, String note, int cursor, Contributions year) {
        /** The cursor stays on an entry when a refresh brings fewer of them. */
        Page {
            cursor = Math.clamp(
                    cursor,
                    0,
                    data == null
                            ? 0
                            : data.pins().size() + 1 + data.organisations().size());
        }

        Page(long id, String login, Profile data, String note, int cursor) {
            this(id, login, data, note, cursor, null);
        }

        String url() {
            return "https://github.com/" + login;
        }

        boolean reading() {
            return note.equals(READING);
        }

        /** What the cursor is on: null for the profile itself, which comes before {@link #destinations}. */
        Destination selected() {
            return cursor == 0 ? null : destinations().get(cursor - 1);
        }

        /** What Enter opens, in the order the screen shows it: the pins, all repositories, then the organisations. */
        List<Destination> destinations() {
            if (data == null) return List.of();
            List<Destination> all = new ArrayList<>();
            for (var pin : data.pins()) all.add(new Destination(pin.name(), AppState.Screen.REPOSITORY));
            all.add(new Destination(data.login(), AppState.Screen.PICKER));
            for (String group : data.organisations()) all.add(new Destination(group, AppState.Screen.PROFILE));
            return all;
        }
    }

    Page page;

    void year(long id, Contributions year) {
        if (page != null
                && page.id() == id
                && page.data() != null
                && !page.data().organisation())
            page = new Page(id, page.login(), page.data(), page.note(), page.cursor(), year);
    }

    private final LinkedHashMap<String, Profile> cache = new LinkedHashMap<>();

    static Optional<String> owner(PickerState picker) {
        var context = picker.context();
        if (context.confirmEverything()) return Optional.empty();
        if (context.open() && !context.slug().isBlank()) return Optional.of(context.slug());
        if (!context.open()) {
            if (picker.selected().isPresent())
                return picker.selected().map(e -> e.repo().owner());
            var rows = picker.rows();
            if (picker.cursor() >= 0
                    && picker.cursor() < rows.size()
                    && rows.get(picker.cursor()) instanceof PickerState.Row.Header h) {
                if (h.group().equals("Personal")) return picker.login();
                if (!h.group().equals("Cloned locally")) return Optional.of(h.group());
            }
        }
        return switch (context.open() ? picker.chosenOption() : picker.scope()) {
            case RepoScope.Personal ignored -> picker.login();
            case RepoScope.Owner o -> Optional.of(o.login());
            default -> Optional.empty();
        };
    }

    Effect show(long id, String login) {
        page = new Page(id, login, cache.get(login.toLowerCase(Locale.ROOT)), READING, 0);
        return new Effect.LoadProfile(id, login);
    }

    void answer(long id, Optional<Profile> data, String failure) {
        if (page == null || page.id() != id) return;
        if (data.isPresent()) {
            cache.put(page.login().toLowerCase(Locale.ROOT), data.get());
            if (cache.size() > 32) cache.pollFirstEntry();
        }
        page = new Page(
                id,
                page.login(),
                data.orElse(failure.isEmpty() ? null : page.data()),
                data.isPresent() ? "" : failure.isEmpty() ? "No such user or organisation" : failure,
                page.cursor());
    }

    Effect act(Action action, int rows, long id) {
        if (!(action instanceof Command command)) return Effect.NONE;
        switch (command) {
            case CLOSE_OVERLAY -> page = null;
            case REFRESH -> {
                return show(id, page.login());
            }
            case OPEN_BROWSER -> {
                var target = page.selected();
                return AppModel.browse(
                        target == null
                                ? page.url()
                                : "https://github.com/" + target.name()
                                        + (target.screen() == AppState.Screen.PICKER ? "?tab=repositories" : ""));
            }
            case COPY_LINK -> {
                return new Effect.Copy(page.url(), "profile");
            }
            case MOVE_DOWN, MOVE_UP, PAGE_DOWN, PAGE_UP -> {
                int delta = switch (command) {
                    case MOVE_DOWN -> 1;
                    case MOVE_UP -> -1;
                    case PAGE_DOWN -> rows;
                    default -> -rows;
                };
                page = new Page(page.id(), page.login(), page.data(), page.note(), page.cursor() + delta, page.year());
            }
            default -> {}
        }
        return Effect.NONE;
    }
}
