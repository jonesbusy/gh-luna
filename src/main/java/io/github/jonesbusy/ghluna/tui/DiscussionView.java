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
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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
        if (tab.signIn()) {
            lines.add(view.warning("Sign in to see the discussions"));
            lines.add(line("  Run gh auth login, or set GH_TOKEN, then press r.", theme.label()));
        } else if (tab.discussions().isEmpty()) {
            if (tab.failure().isEmpty()) {
                lines.add(view.pending("Asking GitHub for the discussions"));
            }
        } else if (tab.allRows().isEmpty()) {
            lines.add(line(
                    tab.listed().closed()
                            ? "No discussions in this repository."
                            : "No open discussions in this repository. c shows the closed ones.",
                    Style.EMPTY.bold()));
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
                + (tab.scope().closed() ? " · with closed" : "")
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

    private Optional<Line> older(DiscussionsTab tab) {
        if (tab.paging().next().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(
                tab.loading() || tab.paging().growing().isPresent()
                        ? view.pending("Reading older discussions")
                        : line("↓ reads older discussions", theme.label()));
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
