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
import io.github.jonesbusy.ghluna.github.DiscussionClient.Conversation;
import io.github.jonesbusy.ghluna.github.DiscussionClient.Scope;
import io.github.jonesbusy.ghluna.github.DiscussionDetail;
import io.github.jonesbusy.ghluna.github.Lock;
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
    private static final int REPLY_INDENT = 4;
    private static final int POLL_BAR = 16;
    private static final int POLL_VOTES = 14;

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

    // One discussion

    /** The discussion in a tile of facts, then its conversation, the cursor's entry whole and near the middle. */
    Column screen(
            DiscussionScreen screen,
            TextSearch search,
            String place,
            CommentText.Links links,
            int bodyRows,
            int inner,
            Instant now) {
        List<Line> summary = new ArrayList<>(summary(screen, now));
        screen.note().ifPresent(note -> summary.add(view.noteLine(note)));
        int room = AppView.squeezed(summary, new ArrayList<>(), bodyRows - 2 * AppView.TILE_ROWS);
        List<Line> conversation = conversation(screen, search, place, links, room, inner, now);
        // The tiles keep their own height: what the conversation leaves stays empty
        return column(
                        view.fitted("Discussion", "", false, summary),
                        view.fitted(
                                "Conversation",
                                view.searchNote(
                                        search,
                                        place,
                                        () -> TextSearch.sources(screen, inner),
                                        links,
                                        screen.clampedCursor(),
                                        conversationNote(screen),
                                        inner),
                                true,
                                conversation),
                        lines(List.of()))
                .fill();
    }

    private List<Line> summary(DiscussionScreen screen, Instant now) {
        if (screen.discussion().isEmpty()) {
            return List.of(line("#" + screen.number(), Style.EMPTY.bold()));
        }
        Discussion discussion = screen.discussion().get();
        Optional<DiscussionDetail> detail = screen.conversation().map(Conversation::detail);
        List<Line> lines = new ArrayList<>();
        lines.add(line("#" + discussion.number() + "  " + discussion.title(), Style.EMPTY.bold()));
        lines.add(line(
                discussion.category().name() + " · by " + discussion.author() + " · opened "
                        + ago(discussion.createdAt(), now),
                theme.label()));
        String state = discussion.closed()
                ? "closed"
                        + detail.flatMap(DiscussionDetail::closedAs)
                                .map(reason -> " as " + reason)
                                .orElse("")
                : "open";
        lines.add(view.field(
                "State",
                List.of(Span.styled(
                        symbol(discussion) + " " + state
                                + (answer(discussion).isEmpty() ? "" : " · " + answer(discussion)),
                        style(discussion)))));
        if (!discussion.labels().isEmpty()) {
            lines.add(view.field("Labels", view.labelSpans(discussion.labels(), discussion.labelColors())));
        }
        view.lockLine(detail.map(DiscussionDetail::lock)
                        .orElseGet(() -> new Lock(discussion.locked(), Optional.empty())))
                .ifPresent(lines::add);
        if (discussion.upvotes() > 0) {
            boolean mine = detail.map(DiscussionDetail::upvoted).orElse(false);
            lines.add(
                    mine
                            ? view.field(
                                    "Upvotes",
                                    List.of(Span.styled(
                                            discussion.upvotes() + " · yours among them",
                                            Style.EMPTY.fg(theme.accent()).bold())))
                            : view.field("Upvotes", Integer.toString(discussion.upvotes())));
        }
        lines.add(view.link(discussion.url()));
        return lines;
    }

    private static String conversationNote(DiscussionScreen screen) {
        if (screen.conversation().isEmpty()) {
            return "";
        }
        int read = screen.conversation().get().comments().size();
        int total = Math.max(read, screen.conversation().get().total());
        return (read < total ? read + " of " : "")
                + plural(String.valueOf(total), "comment")
                + (screen.loading() ? " ⋯" : "");
    }

    private List<Line> conversation(
            DiscussionScreen screen,
            TextSearch search,
            String place,
            CommentText.Links links,
            int room,
            int inner,
            Instant now) {
        List<Line> before = new ArrayList<>();
        if (screen.signIn()) {
            before.add(view.warning("Sign in to read the discussion: gh auth login, or GH_TOKEN, then press r"));
        }
        screen.failure().ifPresent(message -> before.add(view.failure("Cannot read the discussion: " + message)));
        if (screen.conversation().isEmpty()) {
            if (before.isEmpty()) {
                before.add(view.pending("Asking GitHub for the discussion"));
            }
            return before;
        }
        int rows = Math.max(1, room - before.size());
        boolean airy = rows >= AppView.AIRY_ROWS;
        int limit = Math.min(AppView.ENTRY_ROWS, rows - (airy ? 2 : 1));
        Layout layout = layout(screen, search, place, links, limit, rows, airy, inner, now);
        int spare = rows - layout.lines().size();
        // Rows left free go to a long description, once the comments that could take them are in
        if (spare > 0 && !screen.loading() && limit > 0) {
            layout = layout(screen, search, place, links, limit + spare, rows, airy, inner, now);
        }
        before.addAll(
                layout.lines().size() <= rows
                        ? layout.lines()
                        : AppView.entryWindow(layout.lines(), layout.heads(), layout.start(), layout.end(), rows));
        return before;
    }

    /** The lines around the cursor, where each entry begins, and the rows of the cursor's entry. */
    private record Layout(List<Line> lines, List<Integer> heads, int start, int end) {}

    private Layout layout(
            DiscussionScreen screen,
            TextSearch search,
            String place,
            CommentText.Links links,
            int descriptionLimit,
            int rows,
            boolean airy,
            int inner,
            Instant now) {
        List<DiscussionScreen.Entry> entries = screen.entries();
        int cursor = screen.clampedCursor();
        // Each entry takes a line at least: one further from the cursor than the tile is tall cannot show
        int first = Math.max(0, cursor - rows);
        int last = Math.min(entries.size(), cursor + rows + 1);
        List<Line> lines = new ArrayList<>();
        List<Integer> heads = new ArrayList<>();
        int start = 0;
        int end = 0;
        for (int index = first; index < last; index++) {
            if (airy && index > first) {
                lines.add(Line.empty());
            }
            heads.add(lines.size());
            if (index == cursor) {
                start = lines.size();
            }
            DiscussionScreen.Entry entry = entries.get(index);
            int limit = Math.min(AppView.ENTRY_ROWS, rows - (airy ? 2 : 1));
            lines.addAll(entry(
                    screen,
                    entry,
                    search.marks(place, TextSearch.key(entry.comment())),
                    index == cursor,
                    entry.kind() == DiscussionScreen.Kind.DESCRIPTION ? descriptionLimit : limit,
                    airy,
                    links,
                    inner,
                    now));
            if (index == cursor) {
                end = lines.size();
            }
        }
        if (last == entries.size()) {
            under(screen).ifPresent(under -> {
                if (airy) {
                    lines.add(Line.empty());
                }
                lines.add(under);
            });
        }
        return new Layout(lines, heads, start, end);
    }

    /** The line under the last entry: comments on their way, or not read. */
    private Optional<Line> under(DiscussionScreen screen) {
        Conversation conversation = screen.conversation().orElseThrow();
        int read = conversation.comments().size();
        if (screen.loading()) {
            return read < conversation.total() ? Optional.of(view.pending("Reading older comments")) : Optional.empty();
        }
        if (read < conversation.total()) {
            return Optional.of(line(
                    "The " + (conversation.total() - read)
                            + " oldest comments are not read here: o shows them on GitHub",
                    theme.label()));
        }
        return read == 0 ? Optional.of(line("No comments yet.", theme.label())) : Optional.empty();
    }

    /** The columns a reply is set in under its comment. */
    static int indent(DiscussionScreen.Entry entry) {
        return entry.kind() == DiscussionScreen.Kind.REPLY ? REPLY_INDENT : 0;
    }

    /** One entry, a reply set in under its comment. */
    private List<Line> entry(
            DiscussionScreen screen,
            DiscussionScreen.Entry entry,
            TextSearch.Marks found,
            boolean selected,
            int limit,
            boolean airy,
            CommentText.Links links,
            int inner,
            Instant now) {
        boolean description = entry.kind() == DiscussionScreen.Kind.DESCRIPTION;
        int indent = indent(entry);
        List<Line> poll = description
                ? screen.conversation()
                        .flatMap(read -> read.detail().poll())
                        .map(shown -> poll(shown, selected, inner))
                        .orElse(List.of())
                : List.of();
        List<Line> lines = new ArrayList<>(view.entryLines(
                entry.comment(),
                description,
                marks(entry),
                found,
                selected,
                inner - indent,
                // A deleted comment has no text: its heading keeps the place its replies hang from
                entry.deleted() ? 0 : Math.max(Math.min(1, limit), limit - poll.size()),
                airy,
                links,
                now));
        lines.addAll(poll);
        return indent == 0
                ? lines
                : lines.stream()
                        .map(line -> {
                            List<Span> spans = new ArrayList<>(List.of(Span.raw(" ".repeat(indent))));
                            spans.addAll(line.spans());
                            return Line.from(spans);
                        })
                        .toList();
    }

    private List<Span> marks(DiscussionScreen.Entry entry) {
        List<Span> marks = new ArrayList<>();
        if (entry.answer()) {
            marks.add(Span.styled(" · ✓ answer", Style.EMPTY.fg(theme.success()).bold()));
        }
        if (entry.deleted()) {
            marks.add(Span.styled(" · deleted", theme.label()));
        }
        if (entry.upvotes() > 0) {
            marks.add(Span.styled(
                    " · ↑ " + entry.upvotes(),
                    entry.upvoted() ? Style.EMPTY.fg(theme.accent()).bold() : theme.label()));
        }
        if (entry.replyCount() > entry.replies()) {
            marks.add(Span.styled(" · " + entry.replies() + " of " + entry.replyCount() + " replies", theme.label()));
        }
        return marks;
    }

    /** The poll under the description: each option with a bar, its votes and its share, the user's own marked. */
    private List<Line> poll(DiscussionDetail.Poll poll, boolean selected, int inner) {
        Span gutter = Span.styled("  │ ", Style.EMPTY.fg(selected ? theme.accent() : theme.border()));
        List<Line> lines = new ArrayList<>();
        lines.add(Line.from(
                gutter,
                Span.styled(TerminalText.clean(poll.question()), Style.EMPTY.bold()),
                Span.styled(" · " + plural(String.valueOf(poll.votes()), "vote"), theme.label())));
        int widest = poll.options().stream()
                .mapToInt(option -> CharWidth.of(option.text()))
                .max()
                .orElse(0);
        int text = Math.min(widest, Math.max(8, inner - 4 - 2 - POLL_BAR - POLL_VOTES)) + 1;
        for (DiscussionDetail.Poll.Option option : poll.options()) {
            int share = poll.votes() == 0 ? 0 : Math.round(100f * option.votes() / poll.votes());
            int filled = Math.round(POLL_BAR * share / 100f);
            lines.add(Line.from(
                    gutter,
                    Span.styled(
                            option.mine() ? "✓ " : "  ",
                            Style.EMPTY.fg(theme.accent()).bold()),
                    Span.raw(cell(TerminalText.clean(option.text()), text)),
                    Span.styled("█".repeat(filled), Style.EMPTY.fg(theme.accent())),
                    Span.styled("░".repeat(POLL_BAR - filled), theme.label()),
                    Span.styled(padLeft(option.votes() + " · " + padLeft(share + "%", 4), POLL_VOTES), theme.label())));
        }
        return lines;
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
