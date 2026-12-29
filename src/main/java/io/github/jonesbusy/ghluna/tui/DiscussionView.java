package io.github.jonesbusy.ghluna.tui;

import static dev.tamboui.toolkit.Toolkit.column;
import static io.github.jonesbusy.ghluna.tui.AppView.age;
import static io.github.jonesbusy.ghluna.tui.AppView.ago;
import static io.github.jonesbusy.ghluna.tui.AppView.fit;
import static io.github.jonesbusy.ghluna.tui.AppView.line;
import static io.github.jonesbusy.ghluna.tui.AppView.lines;
import static io.github.jonesbusy.ghluna.tui.AppView.pad;
import static io.github.jonesbusy.ghluna.tui.AppView.padLeft;
import static io.github.jonesbusy.ghluna.tui.AppView.plural;

import dev.tamboui.style.Style;
import dev.tamboui.text.CharWidth;
import dev.tamboui.text.Line;
import dev.tamboui.text.Span;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.elements.Column;
import io.github.jonesbusy.ghluna.github.Discussion;
import io.github.jonesbusy.ghluna.github.DiscussionCategory;
import io.github.jonesbusy.ghluna.github.DiscussionClient.Scope;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** The discussions tab as {@link AppView} draws it. Pure as the rest of the view is. */
final class DiscussionView {

    /** Columns of text from which a row has room for its author. */
    private static final int WITH_AUTHOR = 96;

    /** Columns of text under which a row leaves its category and its counts to the tile of the selected one. */
    private static final int WITH_COUNTS = 70;

    private static final int NUMBER_WIDTH = 7;
    private static final int STATE_WIDTH = 11;
    private static final int COMMENTS_WIDTH = 9;
    private static final int UPVOTES_WIDTH = 8;
    private static final int AGE_WIDTH = 5;
    private static final int ANSWERS_WIDTH = 9;

    private final Theme theme;

    /** The parts every screen shares: tiles, chips, rows. */
    private final AppView view;

    DiscussionView(Theme theme, AppView view) {
        this.theme = theme;
        this.view = view;
    }

    /** The count after the tab's name: GitHub's total, once it said. */
    static String count(DiscussionsTab tab) {
        return tab.paging().total().isPresent() ? " " + tab.paging().total().getAsInt() : "";
    }

    /** The discussions, the selected one in full in a tile underneath. */
    Column list(DiscussionsTab tab, int bodyRows, int inner, Instant now) {
        List<Line> lines = new ArrayList<>();
        Optional<Discussion> selected = Optional.empty();
        tab.notice().ifPresent(note -> lines.add(view.noteLine(note)));
        tab.failure().ifPresent(message -> lines.add(view.failure("Cannot read the discussions: " + message)));
        if (tab.filter().active()) {
            lines.add(view.filterLine(tab.filter().keyword(), tab.filter().typing(), DiscussionSearch.QUALIFIERS));
            searchLine(tab).ifPresent(lines::add);
        }
        if (tab.signIn()) {
            lines.add(view.warning("Sign in to see the discussions"));
            lines.add(line("  Run gh auth login, or set GH_TOKEN, then press r.", theme.label()));
        } else if (tab.discussions().isEmpty()) {
            if (tab.failure().isEmpty()) {
                lines.add(view.pending("Asking GitHub for the discussions"));
            }
        } else if (tab.allRows().isEmpty()) {
            String where = tab.listed()
                    .category()
                    .map(category -> " in " + category.name())
                    .orElse(" in this repository");
            lines.add(line(
                    tab.listed().closed()
                            ? "No discussions" + where + "."
                            : "No open discussions" + where + ". c shows the closed ones.",
                    Style.EMPTY.bold()));
        } else if (tab.rows().isEmpty()) {
            lines.add(line(nothing(tab), theme.label()));
            older(tab).ifPresent(lines::add);
        } else {
            List<Discussion> rows = tab.rows();
            int cursor = tab.clampedCursor();
            lines.add(heading(inner));
            int room = Math.max(1, bodyRows - AppView.TILE_ROWS - AppView.DETAIL_ROWS - lines.size());
            int start = AppView.windowStart(rows.size(), cursor, room);
            Optional<Line> older = older(tab);
            // The row about older discussions takes the last row only once the window reaches the end
            if (older.isPresent() && start + room >= rows.size() && room > 1) {
                room--;
                start = AppView.windowStart(rows.size(), cursor, room);
            }
            for (int index = start; index < Math.min(rows.size(), start + room); index++) {
                lines.add(MouseMap.picking(row(rows.get(index), index == cursor, inner, now), Optional.empty(), index));
            }
            if (start + room >= rows.size() && room > 1) {
                older.ifPresent(lines::add);
            }
            selected = Optional.of(rows.get(cursor));
        }
        String note = listed(tab)
                + tab.scope()
                        .category()
                        .map(category -> " · " + category.name())
                        .orElse("")
                + (tab.scope().closed() ? " · with closed" : "")
                + found(tab)
                + (tab.sort() == DiscussionSort.UPDATED
                        ? ""
                        : " · by " + tab.sort().label().toLowerCase(Locale.ROOT))
                + (tab.loading() && tab.discussions().isPresent() ? " ⋯" : "");
        Element list = view.tile("Discussions", note, true, lines(lines)).fill();
        return (selected.isPresent() ? column(list, detail(selected.get(), now)) : column(list)).fill();
    }

    /** The discussions read, out of GitHub's count when the tab holds fewer: how far back it reaches. */
    private static String listed(DiscussionsTab tab) {
        if (tab.discussions().isEmpty()) {
            return "…";
        }
        int read = tab.allRows().size();
        int total = tab.paging().total().orElse(read);
        return read < total ? read + " of " + total : String.valueOf(total);
    }

    /** What GitHub's search found for the keyword, after the count of the list. */
    private static String found(DiscussionsTab tab) {
        if (!tab.searchShown()) {
            return "";
        }
        int read = tab.found().discussions().size();
        int total = tab.found().total();
        return " · " + (read < total ? read + " of " : "") + total + " found on GitHub";
    }

    /** Under the keyword: GitHub's search under way, why it failed, or that Enter asks it. */
    private Optional<Line> searchLine(DiscussionsTab tab) {
        FoundDiscussions found = tab.found();
        String keyword = tab.filter().keyword();
        if (found.answers(keyword)) {
            if (found.searching().isPresent()) {
                return Optional.of(view.pending("Searching GitHub for the discussions matching \"" + keyword + "\""));
            }
            return found.failure().map(message -> view.warning("Cannot search GitHub: " + message));
        }
        return tab.filter().typing() && tab.wantsSearch()
                ? Optional.of(line("Enter searches all of GitHub's discussions", theme.label()))
                : Optional.empty();
    }

    /** Why the keyword keeps no row: a list GitHub has more of was only searched as far back as it reaches. */
    private static String nothing(DiscussionsTab tab) {
        boolean partial = tab.paging().next().isPresent() && !tab.searchShown();
        return "Nothing matches \"" + tab.filter().keyword() + "\""
                + (partial ? " in the " + tab.allRows().size() + " read" : "") + ".";
    }

    /** The hints of the tab, with what Esc undoes first. */
    static List<KeyMap.Hint> escape(DiscussionsTab tab, List<KeyMap.Hint> hints) {
        if (tab.filter().active()) {
            return KeyMap.withEscape(hints, "clear");
        }
        return tab.scope().category().isPresent() ? KeyMap.withEscape(hints, "all categories") : hints;
    }

    /** The popup of {@code w}: the categories, what each is for, and which ones take an answer. */
    Element categories(RepoPopup.Categories popup, Scope scope, int width, int height) {
        int dialogWidth = AppView.readerWidth(width);
        int inner = dialogWidth - 4;
        List<Line> rows = new ArrayList<>();
        popup.failure().ifPresent(message -> rows.add(view.failure("Cannot read the categories: " + message)));
        if (popup.categories().isEmpty() && popup.failure().isEmpty()) {
            rows.add(view.pending("Asking GitHub for the categories"));
        }
        List<DiscussionCategory> categories = popup.categories().orElse(List.of());
        Optional<String> current = scope.category().map(DiscussionCategory::id);
        if (popup.categories().isPresent()) {
            int names = categories.stream()
                    .mapToInt(category -> CharWidth.of(category.name()))
                    .max()
                    .orElse(0);
            int name = Math.min(Math.max(16, names) + 2, inner / 2);
            rows.add(categoryRow("All categories", "", "", current.isEmpty(), popup.cursor() == 0, name, inner));
            for (int index = 0; index < categories.size(); index++) {
                DiscussionCategory category = categories.get(index);
                rows.add(categoryRow(
                        category.name(),
                        category.description(),
                        category.answerable() ? "✓ answers" : "",
                        current.filter(category.id()::equals).isPresent(),
                        popup.cursor() == index + 1,
                        name,
                        inner));
            }
        }
        int room = Math.max(1, height - 2 - 2 - 2);
        List<Element> elements = new ArrayList<>();
        AppView.window(rows, popup.cursor(), room).forEach(row -> elements.add(AppView.lineElement(row)));
        elements.add(AppView.lineElement(Line.empty()));
        elements.add(AppView.lineElement(view.chooseKeys("choose", "show it", "close")));
        return view.popup(" Categories ", elements)
                .width(dialogWidth)
                .length(Math.min(height - 2, elements.size() + 2));
    }

    private Line categoryRow(
            String name, String description, String answers, boolean current, boolean selected, int width, int inner) {
        int text = inner - 4 - width - ANSWERS_WIDTH;
        return view.selectable(
                List.of(
                        view.marker(selected),
                        Span.styled(current ? "● " : "  ", Style.EMPTY.fg(theme.accent())),
                        Span.styled(cell(name, width), current ? Style.EMPTY.bold() : Style.EMPTY),
                        Span.styled(cell(TerminalText.clean(description), text), theme.label()),
                        Span.styled(padLeft(answers, ANSWERS_WIDTH), Style.EMPTY.fg(theme.success()))),
                selected,
                inner);
    }

    private Optional<Line> older(DiscussionsTab tab) {
        if (tab.searchShown()) {
            return older(tab.found());
        }
        if (tab.paging().next().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(
                tab.loading() || tab.paging().growing().isPresent()
                        ? view.pending("Reading older discussions")
                        : line("↓ reads older discussions", theme.label()));
    }

    private Optional<Line> older(FoundDiscussions found) {
        if (found.growing().isPresent()) {
            return Optional.of(view.pending("Reading more of what GitHub found"));
        }
        if (found.canGrow()) {
            return Optional.of(line("↓ reads more of what GitHub found", theme.label()));
        }
        return found.discussions().size() < found.total() && found.discussions().size() >= FoundDiscussions.LIMIT
                ? Optional.of(line(
                        "GitHub's search lists no more than " + FoundDiscussions.LIMIT + ": narrow the keyword",
                        theme.label()))
                : Optional.empty();
    }

    /** The widths of a row's columns, those without room at 0. */
    private record Columns(int title, int category, int author, int comments, int upvotes) {

        static Columns of(int inner) {
            boolean counts = inner >= WITH_COUNTS;
            int category = counts ? Math.min(20, Math.max(12, inner / 6)) : 0;
            int author = inner >= WITH_AUTHOR ? 14 : 0;
            int comments = counts ? COMMENTS_WIDTH : 0;
            int upvotes = counts ? UPVOTES_WIDTH : 0;
            int title = inner - 2 - 2 - NUMBER_WIDTH - category - author - STATE_WIDTH - comments - upvotes - AGE_WIDTH;
            return new Columns(Math.max(8, title), category, author, comments, upvotes);
        }
    }

    /** What each column holds: the counts would not say what they count. */
    private Line heading(int inner) {
        Columns columns = Columns.of(inner);
        return line(
                " ".repeat(4)
                        + cell("", NUMBER_WIDTH)
                        + cell("title", columns.title())
                        + cell("category", columns.category())
                        + cell("author", columns.author())
                        + cell("state", STATE_WIDTH)
                        + number("comments", columns.comments())
                        + number("upvotes", columns.upvotes())
                        + number("age", AGE_WIDTH),
                theme.label());
    }

    private Line row(Discussion discussion, boolean selected, int inner, Instant now) {
        Columns columns = Columns.of(inner);
        // A number wider than its column takes the cells from the title, so the columns after it stay in line
        int over = Math.max(0, CharWidth.of("#" + discussion.number()) + 1 - NUMBER_WIDTH);
        return view.selectable(
                List.of(
                        view.marker(selected),
                        Span.styled(symbol(discussion) + " ", style(discussion)),
                        Span.styled(pad("#" + discussion.number(), NUMBER_WIDTH + over), theme.label()),
                        Span.raw(cell(discussion.title(), Math.max(2, columns.title() - over))),
                        Span.styled(cell(discussion.category().name(), columns.category()), theme.label()),
                        Span.styled(cell(discussion.author(), columns.author()), theme.label()),
                        Span.styled(cell(state(discussion), STATE_WIDTH), style(discussion)),
                        Span.raw(number(String.valueOf(discussion.comments()), columns.comments())),
                        Span.raw(number(String.valueOf(discussion.upvotes()), columns.upvotes())),
                        Span.styled(number(age(discussion.updatedAt(), now), AGE_WIDTH), theme.label())),
                selected,
                inner);
    }

    /** {@code text} in a column of {@code width}, its last cell kept empty; nothing in a column without room. */
    private static String cell(String text, int width) {
        return width <= 0 ? "" : fit(text, width - 1) + " ";
    }

    private static String number(String text, int width) {
        return width <= 0 ? "" : padLeft(text, width);
    }

    /** The state as a symbol, so it reads without colour too. */
    static String symbol(Discussion discussion) {
        return discussion.answered() ? "✓" : discussion.closed() ? "–" : discussion.unanswered() ? "○" : "●";
    }

    /** The one word a row has room for: a pinned one comes first whatever its age, so the word says why. */
    private static String state(Discussion discussion) {
        if (discussion.closed()) {
            return "closed";
        }
        return discussion.pinned() ? "pinned" : discussion.locked() ? "locked" : answer(discussion);
    }

    /** Whether it has its answer; nothing in a category that takes none. */
    private static String answer(Discussion discussion) {
        return discussion.answered() ? "answered" : discussion.unanswered() ? "unanswered" : "";
    }

    private Style style(Discussion discussion) {
        if (discussion.answered()) {
            return Style.EMPTY.fg(theme.success());
        }
        return discussion.closed() || !discussion.unanswered() ? theme.label() : Style.EMPTY.fg(theme.warning());
    }

    /** The selected discussion in full: the rows cut its title, and have room for one word of its state. */
    private Element detail(Discussion discussion, Instant now) {
        List<Span> heading = new ArrayList<>(
                List.of(Span.styled("#" + discussion.number() + "  " + discussion.title(), Style.EMPTY.bold())));
        if (!discussion.labels().isEmpty()) {
            heading.add(Span.raw("  "));
            heading.addAll(view.labelSpans(discussion.labels(), discussion.labelColors()));
        }
        List<String> states = new ArrayList<>(List.of(discussion.closed() ? "closed" : "open"));
        if (!answer(discussion).isEmpty()) {
            states.add(answer(discussion));
        }
        if (discussion.locked()) {
            states.add("locked");
        }
        if (discussion.pinned()) {
            states.add("pinned");
        }
        List<String> facts = List.of(
                discussion.category().name(),
                "by " + discussion.author(),
                plural(String.valueOf(discussion.comments()), "comment"),
                plural(String.valueOf(discussion.upvotes()), "upvote"),
                ago(discussion.updatedAt(), now));
        return view.fitted(
                "Selected",
                "",
                false,
                List.of(
                        Line.from(heading),
                        Line.from(
                                Span.styled(
                                        String.join(" · ", states),
                                        style(discussion).bold()),
                                Span.styled(" · " + String.join(" · ", facts), theme.label())),
                        view.link(discussion.url())));
    }
}
