package io.github.jonesbusy.ghluna.tui;

import static dev.tamboui.toolkit.Toolkit.column;
import static dev.tamboui.toolkit.Toolkit.row;
import static dev.tamboui.toolkit.Toolkit.spacer;
import static dev.tamboui.toolkit.Toolkit.sparkline;
import static io.github.jonesbusy.ghluna.tui.AppView.TILE_COLUMNS;
import static io.github.jonesbusy.ghluna.tui.AppView.TILE_ROWS;
import static io.github.jonesbusy.ghluna.tui.AppView.cut;
import static io.github.jonesbusy.ghluna.tui.AppView.fit;
import static io.github.jonesbusy.ghluna.tui.AppView.line;
import static io.github.jonesbusy.ghluna.tui.AppView.lineElement;
import static io.github.jonesbusy.ghluna.tui.AppView.lines;
import static io.github.jonesbusy.ghluna.tui.AppView.plural;
import static io.github.jonesbusy.ghluna.tui.AppView.starCount;
import static io.github.jonesbusy.ghluna.tui.AppView.thousands;
import static io.github.jonesbusy.ghluna.tui.AppView.window;
import static io.github.jonesbusy.ghluna.tui.AppView.wrap;

import dev.tamboui.style.Style;
import dev.tamboui.text.CharWidth;
import dev.tamboui.text.Line;
import dev.tamboui.text.Span;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.elements.Panel;
import io.github.jonesbusy.ghluna.github.ProfileClient.Contributions;
import io.github.jonesbusy.ghluna.github.ProfileClient.Pin;
import io.github.jonesbusy.ghluna.github.ProfileClient.Profile;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** The profile screen as {@link AppView} draws it: who it is, their repositories, organisations and contributions. */
final class ProfileView {

    /** From this width the organisations stand beside the repositories instead of under them. */
    private static final int SIDE_BY_SIDE = 80;

    /** From this height the contributions have a tile with bars, below it a single line. */
    private static final int CHART_HEIGHT = 20;

    /** Rows the lists keep, borders included, while the cursor is in them. */
    private static final int LIST_ROWS = 7;

    private final Theme theme;
    private final AppView view;

    ProfileView(Theme theme, AppView view) {
        this.theme = theme;
        this.view = view;
    }

    /** The rows of a list, and which of them holds the cursor: -1 when it is elsewhere. */
    private record Section(List<Line> lines, int cursorLine) {
        boolean focused() {
            return cursorLine >= 0;
        }

        List<Line> shown(int room) {
            return window(lines, Math.max(0, cursorLine), room);
        }
    }

    // Digests and tags can be wider than the terminal with no spaces to wrap at.
    private void packageDetail(List<Line> lines, String value, int width) {
        var part = new StringBuilder();
        int used = 0;
        for (var points = clean(value).codePoints().iterator(); points.hasNext(); ) {
            int point = points.nextInt();
            int cells = CharWidth.of(Character.toString(point));
            if (used > 0 && used + cells > width) {
                lines.add(line(part.toString(), theme.label()));
                part.setLength(0);
                used = 0;
            }
            part.appendCodePoint(point);
            used += cells;
        }
        lines.add(line(part.toString(), theme.label()));
    }

    private Element packages(ProfileModel.Packages p, int width, int height) {
        int inner = width - TILE_COLUMNS;
        var shown = p.shown();
        var content = new ArrayList<Line>();
        boolean versions = p.versions() != null;
        String title = "@" + p.owner().login() + " · Packages";
        if (versions) title += " · " + clean(p.list().selected().name());
        if (!shown.note().isEmpty()) {
            // Over rows, it says why a refresh did not replace them
            boolean stale = !shown.items().isEmpty();
            content.addAll(wrap(
                    line(
                            (stale ? "! " : "") + clean(shown.note()),
                            stale ? Style.EMPTY.fg(theme.warning()) : theme.label()),
                    inner));
        }
        if (shown.items().isEmpty() && shown.note().isEmpty()) {
            content.add(line(versions ? "No versions" : "No visible packages", theme.label()));
        } else if (!shown.items().isEmpty()) {
            int above = content.size();
            int name = inner / 2 - 2;
            int middle = inner - name - 14;
            content.add(line(
                    "  " + fit(versions ? "Version" : "Package", name) + " "
                            + fit(versions ? "Tags" : "Repository", middle) + " " + (versions ? "Published" : "Type"),
                    theme.label()));
            List<Line> detail = new ArrayList<>();
            if (versions) {
                var v = p.versions().selected();
                packageDetail(detail, v.name(), inner);
                if (!v.tags().isEmpty()) packageDetail(detail, "Tags: " + String.join(", ", v.tags()), inner);
            } else {
                var selected = p.list().selected();
                if (CharWidth.of(selected.name()) > name) packageDetail(detail, selected.name(), inner);
                if (CharWidth.of(selected.repository()) > middle) packageDetail(detail, selected.repository(), inner);
            }
            int room = Math.max(1, height - TILE_ROWS - 2 - above - Math.min(detail.size(), height / 3));
            int start = AppView.windowStart(shown.items().size(), shown.cursor(), room);
            for (int i = start; i < Math.min(start + room, shown.items().size()); i++) {
                boolean selected = i == shown.cursor();
                String label, info, last;
                if (versions) {
                    var v = p.versions().items().get(i);
                    label = v.name();
                    info = String.join(", ", v.tags());
                    last = v.published();
                } else {
                    var entry = p.list().items().get(i);
                    label = entry.name();
                    info = entry.repository();
                    last = entry.type();
                }
                content.add(view.selectable(
                        List.of(
                                view.marker(selected),
                                Span.styled(fit(clean(label), name) + " ", view.referenceStyle()),
                                Span.styled(fit(info.isBlank() ? "—" : clean(info), middle) + " ", Style.EMPTY),
                                Span.styled(clean(last), theme.label())),
                        selected,
                        inner));
            }
            content.addAll(detail);
        }
        return view.tile(title, shown.reading() ? "⋯" : "", true, lines(content))
                .fill();
    }

    Element screen(ProfileModel.Page page, int width, int height) {
        if (page.packages() != null) return packages(page.packages(), width, height);
        List<Element> parts = new ArrayList<>();
        List<Line> card = card(page, width - TILE_COLUMNS);
        int cardRows = card.size() + TILE_ROWS;
        if (page.data() == null) {
            parts.add(cardTile(page, card).length(cardRows));
            parts.add(spacer());
            return column(parts.toArray(Element[]::new)).fill();
        }
        int chartRows = page.year() == null ? 0 : chartRows(page.year(), height);
        int room = height - 1 - chartRows;
        // On a short terminal the card gives way to the lists only once the cursor is in them
        int kept = page.cursor() == 0 ? 0 : LIST_ROWS;
        cardRows = Math.min(cardRows, room - kept);
        parts.add(cardTile(page, card).length(cardRows));
        if (room - cardRows > TILE_ROWS) {
            parts.add(lists(page, width, room - cardRows));
        }
        if (page.year() != null) {
            parts.add(contributions(page.year(), width, chartRows));
        }
        parts.add(spacer());
        return column(parts.toArray(Element[]::new)).fill();
    }

    // Identity

    private Panel cardTile(ProfileModel.Page page, List<Line> card) {
        Profile profile = page.data();
        String login = "@" + (profile == null ? page.login() : profile.login());
        if (profile == null) {
            return view.tile(login, "", true, lines(card));
        }
        String name = clean(profile.name());
        List<String> note = new ArrayList<>();
        if (!name.isEmpty()) {
            note.add(login);
        }
        if (!profile.pronouns().isBlank()) {
            note.add(clean(profile.pronouns()));
        }
        note.add(profile.organisation() ? "Organisation" : "User");
        if (page.reading()) {
            note.add("refreshing…");
        }
        return view.tile(name.isEmpty() ? login : name, String.join(" · ", note), page.cursor() == 0, lines(card));
    }

    private List<Line> card(ProfileModel.Page page, int inner) {
        List<Line> card = new ArrayList<>();
        Profile profile = page.data();
        if (page.reading() && profile == null) {
            card.add(line(page.note(), theme.label()));
        } else if (!page.reading() && !page.note().isEmpty()) {
            card.addAll(wrap(line("! " + clean(page.note()), Style.EMPTY.fg(theme.warning())), inner));
        }
        if (profile == null) {
            return card;
        }
        if (profile.verified()) {
            card.add(line("✓ Verified", Style.EMPTY.fg(theme.success())));
        }
        String status = clean(profile.status());
        if (profile.busy()) {
            List<Span> busy = new ArrayList<>(List.of(
                    Span.styled("! Busy", Style.EMPTY.fg(theme.warning()).bold())));
            if (!status.isEmpty()) {
                busy.add(Span.raw(" " + status));
            }
            card.addAll(wrap(Line.from(busy), inner));
        } else if (!status.isEmpty()) {
            card.addAll(wrap(line(status, theme.label()), inner));
        }
        if (!profile.bio().isBlank()) {
            card.addAll(wrap(Line.from(clean(profile.bio())), inner));
        }
        List<List<Span>> facts = new ArrayList<>();
        fact(facts, "Company", profile.company(), Style.EMPTY);
        fact(facts, "Location", profile.location(), Style.EMPTY);
        fact(facts, "Website", profile.website(), view.referenceStyle());
        fact(facts, "Since", profile.since(), Style.EMPTY);
        card.addAll(joined(facts, inner));
        List<List<Span>> counts = new ArrayList<>();
        if (profile.followers() != null) {
            counts.add(count(profile.followers(), profile.followers() == 1 ? "follower" : "followers"));
        }
        if (profile.following() != null) {
            counts.add(count(profile.following(), "following"));
        }
        card.addAll(joined(counts, inner));
        if (card.isEmpty()) {
            card.add(line("No public details", theme.label()));
        }
        return card;
    }

    private void fact(List<List<Span>> facts, String label, String value, Style style) {
        if (!value.isBlank()) {
            facts.add(List.of(Span.styled(label + " ", theme.label()), Span.styled(clean(value), style)));
        }
    }

    private List<Span> count(int count, String noun) {
        return List.of(
                Span.styled(thousands(count), Style.EMPTY.fg(theme.accent()).bold()),
                Span.styled(" " + noun, theme.label()));
    }

    /** The groups on as few rows as they need: a row breaks between two groups, never inside one. */
    private List<Line> joined(List<List<Span>> groups, int inner) {
        List<Line> rows = new ArrayList<>();
        Line row = null;
        for (List<Span> group : groups) {
            Line next = Line.from(group);
            if (row != null && row.width() + 3 + next.width() <= inner) {
                row = row.append(Span.styled(" · ", theme.label())).append(next);
                continue;
            }
            if (row != null) {
                rows.add(row);
            }
            row = next;
        }
        if (row != null) {
            rows.add(row);
        }
        return rows;
    }

    // Repositories and organisations

    private Element lists(ProfileModel.Page page, int width, int room) {
        List<String> organisations = page.data().organisations();
        List<Pin> pins = page.data().pins();
        String pinned = pins.isEmpty() ? "" : pins.size() + " pinned";
        if (organisations.isEmpty() || width < SIDE_BY_SIDE) {
            int inner = width - TILE_COLUMNS;
            Section all = repositories(page, inner);
            if (!organisations.isEmpty()) {
                Section groups = organisations(page, inner);
                List<Line> lines = new ArrayList<>(all.lines());
                lines.add(Line.empty());
                lines.add(line("Organisations", Style.EMPTY.bold()));
                int cursorLine = groups.focused() ? lines.size() + groups.cursorLine() : all.cursorLine();
                lines.addAll(groups.lines());
                all = new Section(lines, cursorLine);
            }
            int rows = Math.min(room, all.lines().size() + TILE_ROWS);
            return view.tile("Repositories", pinned, all.focused(), lines(all.shown(rows - TILE_ROWS)))
                    .length(rows);
        }
        int side = Math.clamp(width / 3, 26, 40);
        Section repositories = repositories(page, width - side - TILE_COLUMNS);
        Section groups = organisations(page, side - TILE_COLUMNS);
        int rows = Math.min(
                room, Math.max(repositories.lines().size(), groups.lines().size()) + TILE_ROWS);
        return row(
                        view.tile(
                                        "Repositories",
                                        pinned,
                                        repositories.focused(),
                                        lines(repositories.shown(rows - TILE_ROWS)))
                                .fill(),
                        view.tile(
                                        "Organisations",
                                        Integer.toString(organisations.size()),
                                        groups.focused(),
                                        lines(groups.shown(rows - TILE_ROWS)))
                                .length(side))
                .length(rows);
    }

    private Section repositories(ProfileModel.Page page, int inner) {
        List<Line> lines = new ArrayList<>();
        int cursorLine = -1;
        int entry = 0;
        for (Pin pin : page.data().pins()) {
            boolean selected = ++entry == page.cursor();
            if (selected) {
                cursorLine = lines.size();
            }
            String language = pin.language().isBlank() ? "" : clean(pin.language()) + "  ";
            String stars = "★ " + starCount(pin.stars());
            int name = inner - 2 - 1 - CharWidth.of(language) - CharWidth.of(stars);
            lines.add(view.selectable(
                    List.of(
                            view.marker(selected),
                            Span.styled(fit(clean(pin.name()), name) + " ", view.referenceStyle()),
                            Span.styled(language, Style.EMPTY.fg(theme.type())),
                            Span.styled(stars, Style.EMPTY.fg(theme.warning()))),
                    selected,
                    inner));
            if (!pin.description().isBlank()) {
                lines.add(line("  " + cut(clean(pin.description()), inner - 2), theme.label()));
            }
        }
        boolean selected = ++entry == page.cursor();
        if (selected) {
            cursorLine = lines.size();
        }
        List<Span> all =
                new ArrayList<>(List.of(view.marker(selected), Span.styled("All repositories", Style.EMPTY.bold())));
        if (page.data().repositories() != null) {
            all.add(Span.styled("  " + thousands(page.data().repositories()) + " public", theme.label()));
        }
        lines.add(view.selectable(all, selected, inner));
        return new Section(lines, cursorLine);
    }

    private Section organisations(ProfileModel.Page page, int inner) {
        List<Line> lines = new ArrayList<>();
        int first = page.data().pins().size() + 2;
        int cursorLine = page.cursor() >= first ? page.cursor() - first : -1;
        for (String organisation : page.data().organisations()) {
            boolean selected = lines.size() == cursorLine;
            lines.add(view.selectable(
                    List.of(
                            view.marker(selected),
                            Span.styled(cut("@" + clean(organisation), inner - 2), view.referenceStyle())),
                    selected,
                    inner));
        }
        return new Section(lines, cursorLine);
    }

    // Contributions

    private static boolean quiet(Contributions year) {
        return year.total() == 0 || year.weeks().isEmpty();
    }

    private static int chartRows(Contributions year, int height) {
        if (height < CHART_HEIGHT) {
            return 1;
        }
        return TILE_ROWS + (quiet(year) || height < 24 ? 1 : 2);
    }

    private Element contributions(Contributions year, int width, int rows) {
        String hidden = year.restricted() ? " · private activity" : "";
        String total = year.total() == 0
                ? "No visible contributions in the last year"
                : plural(thousands(year.total()), "visible contribution") + " in the last year";
        if (rows == 1) {
            return lineElement(line("  " + total + hidden, theme.label()));
        }
        if (quiet(year)) {
            return view.tile("Contributions", "", false, lines(List.of(line(total + hidden, theme.label()))))
                    .length(rows);
        }
        int bars = rows - TILE_ROWS;
        int inner = width - TILE_COLUMNS;
        int[] weeks = year.weeks().stream().mapToInt(Integer::intValue).toArray();
        return view.tile(
                        "Contributions",
                        thousands(year.total()) + " in the last year" + hidden,
                        false,
                        sparkline(widened(AppView.barHeights(weeks, inner, bars), inner))
                                .color(theme.success())
                                .fill())
                .length(rows);
    }

    /** Each bar over as many columns as all of them have room for, so a wide tile is not left half empty. */
    private static long[] widened(long[] bars, int columns) {
        int each = Math.max(1, columns / bars.length);
        return IntStream.range(0, bars.length * each)
                .mapToLong(column -> bars[column / each])
                .toArray();
    }

    /** Text from GitHub on one row, without what would break its width. */
    private static String clean(String text) {
        return TerminalText.clean(text.replaceAll("\\s+", " ")).strip();
    }
}
