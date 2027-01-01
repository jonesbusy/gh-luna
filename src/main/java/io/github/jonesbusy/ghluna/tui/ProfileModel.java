package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ProfileClient.Contributions;
import io.github.jonesbusy.ghluna.github.ProfileClient.PackageEntry;
import io.github.jonesbusy.ghluna.github.ProfileClient.PackageOwner;
import io.github.jonesbusy.ghluna.github.ProfileClient.Profile;
import io.github.jonesbusy.ghluna.github.ProfileClient.Version;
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
    private static final String READING_PACKAGES = "Reading packages…";
    private static final String READING_VERSIONS = "Reading versions…";

    /** Whether GitHub has a profile for {@code author}: a bot and a deleted account have none. */
    static boolean profiled(String author) {
        return !author.isBlank() && !author.endsWith("[bot]") && !author.equalsIgnoreCase("ghost");
    }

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

    /** The profile Esc goes back to is on screen again: what was under it is the caller's to put back. */
    Step restore() {
        var step = trail.removeLast();
        page = step.page();
        return step;
    }

    /**
     * Forgets the profiles once the user left what they opened for another home, which has its own way back. Returns
     * the feed as it was before a profile's activity took its place, if one did.
     */
    Optional<Feed> leftBehind(AppState state) {
        if (page != null || trail.isEmpty() || holds(trail.getLast().destination(), state)) return Optional.empty();
        var feed = trail.stream()
                .filter(step -> step.destination() == AppState.Screen.FEED)
                .map(step -> step.state().feed())
                .findFirst();
        trail.clear();
        return feed;
    }

    private static boolean holds(AppState.Screen destination, AppState state) {
        return switch (destination) {
            case REPOSITORY -> state.home() == AppState.Screen.PICKER && state.screen() != AppState.Screen.PICKER;
            case PICKER, FEED -> state.home() == destination;
            default -> true;
        };
    }

    record Page(long id, String login, Profile data, String note, int cursor, Contributions year, Packages packages) {
        Page withPackages(Packages value) {
            return new Page(id, login, data, note, cursor, year, value);
        }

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
            this(id, login, data, note, cursor, null, null);
        }

        String url() {
            return "https://github.com/" + login;
        }

        /** The page on GitHub of what the cursor is on, which {@code o} opens and {@code O} copies. */
        String selectedUrl() {
            var target = selected();
            return target == null
                    ? url()
                    : "https://github.com/" + target.name()
                            + (target.screen() == AppState.Screen.PICKER ? "?tab=repositories" : "");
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

    /** @param reading whether a refresh of {@code items} is on its way: they stay until it answers */
    record Rows<T>(long id, List<T> items, int cursor, String note, boolean reading) {
        Rows(long id, List<T> items, int cursor, String note) {
            this(id, items, cursor, note, false);
        }

        Rows<T> move(int delta) {
            int row = (int) Math.clamp((long) cursor + delta, 0, Math.max(0, items.size() - 1));
            return new Rows<>(id, items, row, note, reading);
        }

        /** Asked again: a list shown stays, and one that could not be read says it is read. */
        Rows<T> rereading(long next, String words) {
            return new Rows<>(next, items, cursor, items.isEmpty() ? words : "", !items.isEmpty());
        }

        Rows<T> settled() {
            return new Rows<>(id, items, cursor, note);
        }

        /** The answer, with the cursor on the row it was on; a refresh that failed keeps the rows and says why. */
        Rows<T> answered(List<T> next, String failure) {
            if (!failure.isEmpty() && !items.isEmpty()) return new Rows<>(id, items, cursor, failure);
            int row = items.isEmpty() ? 0 : next.indexOf(selected());
            return new Rows<>(id, next, row >= 0 ? row : Math.clamp(cursor, 0, Math.max(0, next.size() - 1)), failure);
        }

        T selected() {
            return items.isEmpty() ? null : items.get(cursor);
        }
    }

    record Packages(PackageOwner owner, Rows<PackageEntry> list, Rows<Version> versions) {
        Rows<?> shown() {
            return versions == null ? list : versions;
        }

        Packages withVersions(Rows<Version> rows) {
            return new Packages(owner, list, rows);
        }
    }

    void listed(long id, List<PackageEntry> entries, String failure) {
        var p = page == null ? null : page.packages();
        if (p == null || p.list.id() != id || p.versions != null) return;
        page = page.withPackages(new Packages(p.owner, p.list.answered(entries, failure), null));
    }

    void versioned(long id, List<Version> entries, String failure) {
        var p = page == null ? null : page.packages();
        if (p == null || p.versions == null || p.versions.id() != id) return;
        page = page.withPackages(p.withVersions(p.versions.answered(entries, failure)));
    }

    Effect packages(Action action, int rows, long id, Optional<String> viewer) {
        var p = page.packages();
        if (p == null) {
            var data = page.data();
            if (data == null) return Effect.NONE;
            var owner = new PackageOwner(
                    data.login(),
                    data.organisation(),
                    viewer.filter(data.login()::equalsIgnoreCase).isPresent());
            page = page.withPackages(new Packages(owner, new Rows<>(id, List.of(), 0, READING_PACKAGES), null));
            return new Effect.LoadPackages(id, owner);
        }
        var entry = p.list.selected();
        if (action == Command.CLOSE_OVERLAY) {
            page = page.withPackages(p.versions == null ? null : p.withVersions(null));
        } else if (action == Command.OPEN && entry != null && p.versions == null) {
            page = page.withPackages(
                    new Packages(p.owner, p.list.settled(), new Rows<>(id, List.of(), 0, READING_VERSIONS)));
            return new Effect.LoadVersions(id, p.owner, entry);
        } else if (action == Command.REFRESH || action == Command.REPLY) {
            if (p.shown().reading() || p.shown().note().startsWith("Reading")) return Effect.NONE;
            if (p.versions != null) {
                page = page.withPackages(p.withVersions(p.versions.rereading(id, READING_VERSIONS)));
                return new Effect.LoadVersions(id, p.owner, entry);
            }
            page = page.withPackages(new Packages(p.owner, p.list.rereading(id, READING_PACKAGES), null));
            return new Effect.LoadPackages(id, p.owner);
        } else if ((action == Command.OPEN_BROWSER || action == Command.COPY_LINK)
                && entry != null
                && !entry.url().isBlank()) {
            return action == Command.COPY_LINK ? new Effect.Copy(entry.url(), "package") : AppModel.browse(entry.url());
        } else if (action instanceof Command command) {
            int delta = AppModel.scrollStep(command, rows).orElse(0);
            if (delta != 0)
                page = page.withPackages(
                        p.versions == null
                                ? new Packages(p.owner, p.list.move(delta), null)
                                : p.withVersions(p.versions.move(delta)));
        }
        return Effect.NONE;
    }

    Page page;

    void year(long id, Contributions year) {
        if (page == null
                || page.id() != id
                || (!page.reading() && !page.note().isEmpty())
                || (page.data() != null && page.data().organisation())) return;
        page = new Page(id, page.login(), page.data(), page.note(), page.cursor(), year, page.packages());
        if (page.data() != null) remember();
    }

    private record Cached(Profile profile, Contributions year) {}

    private final LinkedHashMap<String, Cached> cache = new LinkedHashMap<>();

    private void remember() {
        cache.put(page.login().toLowerCase(Locale.ROOT), new Cached(page.data(), page.year()));
        if (cache.size() > 32) cache.pollFirstEntry();
    }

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
        Cached known = cache.getOrDefault(login.toLowerCase(Locale.ROOT), new Cached(null, null));
        page = new Page(id, login, known.profile(), READING, 0, known.year(), null);
        return new Effect.LoadProfile(
                id, login, known.profile() == null || !known.profile().organisation());
    }

    void answer(long id, Optional<Profile> data, String failure) {
        if (page == null || page.id() != id) return;
        Profile profile = data.orElse(failure.isEmpty() ? null : page.data());
        page = new Page(
                id,
                page.login(),
                profile,
                data.isPresent() ? "" : failure.isEmpty() ? "No such user or organisation" : failure,
                page.cursor(),
                data.isEmpty() || profile.organisation() ? null : page.year(),
                page.packages());
        if (data.isPresent()) remember();
    }

    Effect act(Action action, int rows, long id) {
        if (!(action instanceof Command command)) return Effect.NONE;
        switch (command) {
            case CLOSE_OVERLAY -> page = null;
            case REFRESH, REPLY -> {
                if (page.reading()) return Effect.NONE;
                int cursor = page.cursor();
                Effect read = show(id, page.login());
                page = new Page(id, page.login(), page.data(), page.note(), cursor, page.year(), null);
                return read;
            }
            case OPEN_BROWSER -> {
                return AppModel.browse(page.selectedUrl());
            }
            case COPY_LINK -> {
                return new Effect.Copy(page.selectedUrl(), "profile");
            }
            case MOVE_DOWN, MOVE_UP, PAGE_DOWN, PAGE_UP, HOME, END -> {
                int delta = AppModel.scrollStep(command, rows).orElseThrow();
                page = new Page(
                        page.id(), page.login(), page.data(), page.note(), page.cursor() + delta, page.year(), null);
            }
            default -> {}
        }
        return Effect.NONE;
    }
}
