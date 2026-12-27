package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ProfileClient.Profile;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.*;

final class ProfileModel {
    record Page(long id, String login, Profile data, String note, int cursor) {
        String url() {
            return "https://github.com/" + login;
        }

        List<String> rows() {
            List<String> rows = new ArrayList<>();
            if (!note.isEmpty()) rows.add(note);
            var p = data;
            if (p != null) {
                rows.add((p.organisation() ? "Organisation" : "User") + " @" + p.login()
                        + (p.verified() ? " · verified" : ""));
                for (String s : List.of(
                        p.name(),
                        p.pronouns(),
                        p.bio(),
                        p.busy() ? "Busy " + p.status() : p.status(),
                        p.company(),
                        p.location(),
                        p.website())) if (!s.isBlank()) rows.add(s);
                if (!p.since().isEmpty()) rows.add("Member since " + p.since());
                if (p.followers() != null) rows.add(p.followers() + " followers");
                if (p.following() != null) rows.add(p.following() + " following");
                if (p.repositories() != null) rows.add(p.repositories() + " public repositories");
                for (var pin : p.pins()) {
                    rows.add("Pinned " + pin.name() + " · " + pin.stars() + " stars " + pin.language());
                    if (!pin.description().isBlank()) rows.add("  " + pin.description());
                }
                for (String group : p.organisations()) rows.add("Organisation @" + group);
            }
            return rows.stream().map(TerminalText::clean).toList();
        }
    }

    Page page;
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
        page = new Page(id, login, cache.get(login.toLowerCase(Locale.ROOT)), "Reading profile…", 0);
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
                return AppModel.browse(page.url());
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
                page = new Page(
                        page.id(),
                        page.login(),
                        page.data(),
                        page.note(),
                        Math.clamp(
                                page.cursor() + delta,
                                0,
                                Math.max(0, page.rows().size() - 1)));
            }
            default -> {}
        }
        return Effect.NONE;
    }
}
