package io.github.jonesbusy.ghluna.tui;

import static dev.tamboui.toolkit.Toolkit.column;
import static dev.tamboui.toolkit.Toolkit.dialog;
import static dev.tamboui.toolkit.Toolkit.panel;
import static dev.tamboui.toolkit.Toolkit.richText;
import static dev.tamboui.toolkit.Toolkit.row;
import static dev.tamboui.toolkit.Toolkit.spacer;
import static dev.tamboui.toolkit.Toolkit.stack;
import static dev.tamboui.toolkit.Toolkit.text;

import dev.tamboui.layout.Padding;
import dev.tamboui.style.Color;
import dev.tamboui.style.Style;
import dev.tamboui.text.Line;
import dev.tamboui.text.Span;
import dev.tamboui.text.Text;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.elements.TextElement;
import io.github.jonesbusy.ghluna.github.LookupResult;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders the home screen. A pure function of state, size and theme: no I/O, no mutation.
 *
 * <pre>
 *  gh-luna                                            read-only · v0.0.1
 * ╭ Account ───────────────────────────────────────────────────────────────╮
 * │                                                                        │
 * │  ✓ Signed in as octocat                                                │
 * │    The Octocat                                                         │
 * │                                                                        │
 * │  Token source  gh auth token                                           │
 * │  Access        read-only, gh-luna makes no changes on GitHub           │
 * ╰────────────────────────────────────────────────────────────────────────╯
 *  r refresh  ? help  q quit                                    ✓ signed in
 * </pre>
 */
public final class HomeView {

    /** Below this size the screen shows a "too small" message instead of a broken layout. */
    public static final int MIN_WIDTH = 50;

    public static final int MIN_HEIGHT = 12;

    private final Theme theme;
    private final String version;

    public HomeView(Theme theme, String version) {
        this.theme = theme;
        this.version = version;
    }

    public Element render(HomeState state, int width, int height) {
        if (width < MIN_WIDTH || height < MIN_HEIGHT) {
            return tooSmall(width, height);
        }
        Element screen = column(
                header(),
                panel(" Account ", body(state))
                        .rounded()
                        .borderColor(theme.border())
                        .padding(Padding.symmetric(1, 2))
                        .fill(),
                statusBar(state));
        return state.helpVisible() ? stack(screen, help()) : screen;
    }

    private Element header() {
        return row(
                        text(" gh-luna").bold().fg(theme.accent()).fill(),
                        text("read-only · v" + version + " ").dim().right().fill())
                .length(1);
    }

    private Element body(HomeState state) {
        LookupResult account = state.account();
        if (account == null) {
            return lines(
                    line("⋯ Looking up your GitHub account", Style.EMPTY.bold()),
                    line("Reading the token from GH_TOKEN or gh auth token", Style.EMPTY.dim()));
        }
        return switch (account) {
            case LookupResult.SignedIn signedIn ->
                lines(
                        Line.from(
                                Span.styled(
                                        "✓ ", Style.EMPTY.fg(theme.success()).bold()),
                                Span.styled("Signed in as ", Style.EMPTY.bold()),
                                Span.styled(
                                        signedIn.viewer().login(),
                                        Style.EMPTY.fg(theme.accent()).bold())),
                        line(
                                "  "
                                        + (signedIn.viewer().name() == null
                                                ? ""
                                                : signedIn.viewer().name()),
                                Style.EMPTY.dim()),
                        Line.empty(),
                        field("Token source", signedIn.tokenSource()),
                        field("Access", "read-only, gh-luna makes no changes on GitHub"),
                        Line.empty(),
                        line("Pull requests and issues come in the next phase.", Style.EMPTY.dim()));
            case LookupResult.NoToken ignored ->
                lines(
                        status("! ", "No GitHub token found", theme.warning()),
                        Line.empty(),
                        line("Sign in with: gh auth login", Style.EMPTY),
                        line("Or set the GH_TOKEN environment variable.", Style.EMPTY),
                        Line.empty(),
                        line("Then press r to try again.", Style.EMPTY.dim()));
            case LookupResult.Rejected rejected ->
                lines(
                        status("✗ ", "GitHub rejected the token", theme.error()),
                        line("Token source: " + rejected.tokenSource(), Style.EMPTY.dim()),
                        Line.empty(),
                        line("Refresh it with: gh auth refresh", Style.EMPTY),
                        Line.empty(),
                        line("Then press r to try again.", Style.EMPTY.dim()));
            case LookupResult.Failed failed ->
                lines(
                        status("✗ ", "Could not read your account from GitHub", theme.error()),
                        line(failed.message(), Style.EMPTY.dim()),
                        Line.empty(),
                        line("Check your network, then press r to try again.", Style.EMPTY.dim()));
        };
    }

    private Element statusBar(HomeState state) {
        List<Span> spans = new ArrayList<>();
        spans.add(Span.raw(" "));
        for (KeyMap.Hint hint : KeyMap.STATUS_HINTS) {
            spans.add(Span.styled(hint.key(), Style.EMPTY.bold().fg(theme.accent())));
            spans.add(Span.styled(" " + hint.label() + "  ", Style.EMPTY.dim()));
        }
        return row(richText(Text.from(Line.from(spans))).fill(), statusLabel(state))
                .length(1);
    }

    private Element statusLabel(HomeState state) {
        TextElement label;
        if (state.loading()) {
            label = text("⋯ loading ").dim();
        } else {
            label = switch (state.account()) {
                case LookupResult.SignedIn ignored -> text("✓ signed in ").fg(theme.success());
                case LookupResult.NoToken ignored -> text("! no token ").fg(theme.warning());
                case LookupResult.Rejected ignored -> text("✗ token rejected ").fg(theme.error());
                case LookupResult.Failed ignored -> text("✗ offline or error ").fg(theme.error());
                case null -> text(" ");
            };
        }
        return label.right().length(20);
    }

    private Element help() {
        List<Element> rows = new ArrayList<>();
        for (KeyMap.Hint hint : KeyMap.ALL_HINTS) {
            rows.add(richText(Text.from(Line.from(
                            Span.styled(pad(hint.key(), 8), Style.EMPTY.bold().fg(theme.accent())),
                            Span.raw(hint.label()))))
                    .length(1));
        }
        return dialog("Keys", rows.toArray(Element[]::new))
                .rounded()
                .borderColor(theme.accent())
                .width(44)
                .length(rows.size() + 2);
    }

    private Element tooSmall(int width, int height) {
        return column(
                spacer(),
                text("Terminal too small").bold().fg(theme.warning()).centered().length(1),
                text("%d×%d, needs at least %d×%d".formatted(width, height, MIN_WIDTH, MIN_HEIGHT))
                        .dim()
                        .centered()
                        .length(1),
                text("q quit").dim().centered().length(1),
                spacer());
    }

    private Line field(String label, String value) {
        return Line.from(Span.styled(pad(label, 14), Style.EMPTY.dim()), Span.raw(value));
    }

    private static Line status(String symbol, String message, Color color) {
        return Line.from(Span.styled(symbol, Style.EMPTY.fg(color).bold()), Span.styled(message, Style.EMPTY.bold()));
    }

    private static Line line(String content, Style style) {
        return Line.from(Span.styled(content, style));
    }

    private static Element lines(Line... lines) {
        return richText(Text.from(lines)).ellipsis().fill();
    }

    private static String pad(String value, int width) {
        return value.length() >= width ? value + " " : value + " ".repeat(width - value.length());
    }
}
