package io.github.jonesbusy.ghluna.tui;

import static dev.tamboui.toolkit.Toolkit.row;
import static dev.tamboui.toolkit.Toolkit.text;
import static io.github.jonesbusy.ghluna.tui.AppView.age;
import static io.github.jonesbusy.ghluna.tui.AppView.ago;
import static io.github.jonesbusy.ghluna.tui.AppView.confirmWidth;
import static io.github.jonesbusy.ghluna.tui.AppView.end;
import static io.github.jonesbusy.ghluna.tui.AppView.fit;
import static io.github.jonesbusy.ghluna.tui.AppView.indented;
import static io.github.jonesbusy.ghluna.tui.AppView.line;
import static io.github.jonesbusy.ghluna.tui.AppView.lineElement;
import static io.github.jonesbusy.ghluna.tui.AppView.lines;
import static io.github.jonesbusy.ghluna.tui.AppView.pad;
import static io.github.jonesbusy.ghluna.tui.AppView.padLeft;
import static io.github.jonesbusy.ghluna.tui.AppView.padded;
import static io.github.jonesbusy.ghluna.tui.AppView.readerWidth;
import static io.github.jonesbusy.ghluna.tui.AppView.withFind;
import static io.github.jonesbusy.ghluna.tui.AppView.wrap;

import dev.tamboui.style.Style;
import dev.tamboui.text.CharWidth;
import dev.tamboui.text.Line;
import dev.tamboui.text.Span;
import dev.tamboui.toolkit.element.Element;
import io.github.jonesbusy.ghluna.github.AlertClosure;
import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.CodeScanningAlert;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.DismissReason;
import io.github.jonesbusy.ghluna.github.FixingPull;
import io.github.jonesbusy.ghluna.github.NumberedAlert;
import io.github.jonesbusy.ghluna.github.SecretScanningAlert;
import io.github.jonesbusy.ghluna.github.SecurityAdvisory;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The security popup as {@link AppView} draws it: the alerts of each kind, the page of one, a dismissal and its
 * confirmation, and the hints of each. Pure as the rest of the view is.
 */
final class SecurityView {

    private final Theme theme;

    /** The parts every screen shares: tiles, popups, chips. */
    private final AppView view;

    SecurityView(Theme theme, AppView view) {
        this.theme = theme;
        this.view = view;
    }

    /** Rows of an alert's description in the security popup: what the popup, its facts and its key line leave. */
    static int alertTextRows(int height) {
        return Math.max(1, height - 2 - 2 - ALERT_FACT_ROWS - 1);
    }

    /** As {@link #alertTextRows(int)} for {@code alert}: an advisory has one fact more, who reported it. */
    static int alertTextRows(int height, SecurityAlert alert) {
        return Math.max(1, alertTextRows(height) - factRows(alert) + ALERT_FACT_ROWS);
    }

    /** The rows of {@code alert}'s facts, the blank line under them included. */
    private static int factRows(SecurityAlert alert) {
        int facts = switch (alert) {
            case DependabotAlert dependabot -> 6 + (dependabot.closure().isPresent() ? 1 : 0);
            case CodeScanningAlert scanning -> 6 + (scanning.closure().isPresent() ? 1 : 0);
            case SecretScanningAlert secret -> 6 + (secret.resolution().isPresent() ? 1 : 0);
            case SecurityAdvisory _ -> 7;
        };
        return Math.max(ALERT_FACT_ROWS, facts + 1);
    }

    /** The facts above an alert's description, the blank line under them included. */
    private static final int ALERT_FACT_ROWS = 7;

    /**
     * The security popup: one tab per kind of alert, then the open alerts of the kind shown, worst first, and under
     * them the manifest and the advisory of the one under the cursor. Over them, the alert Enter opened.
     */
    Element securityDialog(SecurityPopup popup, AppState.OpenRepo open, int width, int height, Instant now) {
        if (popup.page().isPresent()) {
            return alertDialog(popup.page().get(), open.textLinks(), open.work(), width, height, now);
        }
        int dialogWidth = readerWidth(width);
        int inner = dialogWidth - 4;
        SecurityKind shown = popup.kind();
        ListFilter filter = popup.filter();
        List<SecurityAlert> alerts = popup.rows();
        // With a keyword, how many it keeps of the alerts read, then an order other than the default: "3 of 40 open ·
        // by package"
        Optional<String> count = popup.alerts()
                .map(all -> (filter.keyword().isEmpty() ? "" : alerts.size() + " of ")
                        + alertCount(all, popup.closed(), popup.more(), shown)
                        + (popup.marked().isEmpty()
                                ? ""
                                : " · " + popup.marked().size() + " marked")
                        + (popup.sort() == AlertSort.SEVERITY
                                ? ""
                                : " · by " + popup.sort().label(shown)));
        // The full names side by side when they fit with the count, otherwise the short ones
        boolean full = Stream.of(SecurityKind.values())
                                .mapToInt(kind -> kind.label().length() + 2)
                                .sum()
                        + 1
                        + count.map(String::length).orElse(0)
                <= inner;
        List<Span> tabs = new ArrayList<>();
        tabs.add(Span.raw(" "));
        for (SecurityKind kind : SecurityKind.values()) {
            tabs.add(Span.styled(full ? kind.label() : kind.shortLabel(), tabStyle(popup, kind)));
            tabs.add(Span.raw("  "));
        }
        count.ifPresent(text -> tabs.add(Span.styled(text, theme.label())));
        List<Element> elements = new ArrayList<>();
        elements.add(lineElement(Line.from(tabs)));
        elements.add(lineElement(
                filter.active()
                        ? view.filterLine(filter.keyword(), popup.typing(), SecurityFilter.qualifiers(shown), inner)
                        : Line.empty()));
        List<Line> rows = new ArrayList<>();
        if (popup.alerts().isEmpty()) {
            // The reason says which scope or permission the token lacks: it is wrapped, never cut
            popup.failure()
                    .map(message -> wrap(view.failure("Cannot read the " + shown.title() + ": " + message), inner - 1))
                    .orElseGet(() -> List.of(view.pending("Asking GitHub for the " + shown.title())))
                    .forEach(row -> rows.add(padded(row)));
        } else if (popup.allRows().isEmpty()) {
            rows.add(padded(Line.from(
                    Span.styled("✓ ", Style.EMPTY.fg(theme.success()).bold()),
                    Span.raw((shown.openOnly() ? "No open " + shown.title() : "No " + shown.title()) + "."))));
        } else if (alerts.isEmpty()) {
            rows.add(line(
                    " No " + (shown == SecurityKind.ADVISORIES ? "advisory" : "alert")
                            + " matches: esc clears the filter"
                            + (popup.more() ? ", or move to the end to read more" : ""),
                    theme.label()));
        }
        boolean wide = inner >= 96;
        int packageWidth = shown == SecurityKind.ADVISORIES ? ADVISORY_ID : Math.min(22, Math.max(10, inner / 5));
        // An advisory's state: "published" and "withdrawn" whole
        int ecosystemWidth = inner >= 60 ? (shown == SecurityKind.ADVISORIES ? 10 : 9) : 0;
        // A CVE identifier takes 14 to 16 characters: the advisories' column leaves the rest to the summary
        // How a closed alert was closed, while c lists them: "dismissed", "fixed", "resolved"
        int stateWidth = popup.closed() && shown.openOnly() ? 11 : 0;
        int manifestWidth = wide ? (shown == SecurityKind.ADVISORIES ? 17 : stateWidth > 0 ? 18 : 26) : 0;
        // Who reported an advisory, from 80 columns: it goes after the CVE when space is short
        int reporterWidth = shown == SecurityKind.ADVISORIES && inner >= 70 ? (wide ? 16 : 12) : 0;
        // A Dependabot alert's EPSS from 100 columns: "0.4%"
        int epssWidth = shown == SecurityKind.DEPENDABOT && wide ? 7 : 0;
        int ageWidth = 5;
        int severityWidth = 11;
        boolean marks = !popup.marked().isEmpty();
        int summaryWidth = Math.max(
                4,
                inner
                        - 2
                        - (marks ? AppView.CHECKBOX_WIDTH : 0)
                        - severityWidth
                        - packageWidth
                        - ecosystemWidth
                        - manifestWidth
                        - reporterWidth
                        - epssWidth
                        - stateWidth
                        - ageWidth);
        IntFunction<Line> alertRow = index -> {
            SecurityAlert alert = alerts.get(index);
            boolean selected = index == popup.cursor();
            List<Span> spans = new ArrayList<>();
            spans.add(view.marker(selected));
            // Once an alert is marked, every row keeps a column for the box so the columns stay aligned
            if (marks) {
                boolean dismissible =
                        alert instanceof NumberedAlert && alert.state().equals("open");
                spans.add(AppView.checkbox(popup.marked().contains(alert.id()), dismissible));
            }
            spans.add(Span.styled(
                    pad(severitySymbol(alert.severity()) + " " + alert.severityLabel(), severityWidth),
                    severityStyle(alert.severity())));
            if (stateWidth > 0) {
                spans.add(Span.styled(
                        fit(alert.state().equals("open") ? "" : alert.state().replace('_', '-'), stateWidth - 1) + " ",
                        theme.label()));
            }
            switch (alert) {
                case DependabotAlert dependabot -> {
                    spans.add(Span.styled(fit(dependabot.packageName(), packageWidth - 1) + " ", Style.EMPTY.bold()));
                    if (ecosystemWidth > 0) {
                        spans.add(Span.styled(fit(dependabot.ecosystem(), ecosystemWidth - 1) + " ", theme.label()));
                    }
                    if (manifestWidth > 0) {
                        spans.add(Span.styled(fit(dependabot.manifest(), manifestWidth - 1) + " ", theme.label()));
                    }
                    if (epssWidth > 0) {
                        spans.add(Span.styled(
                                padLeft(
                                                dependabot
                                                        .epss()
                                                        .map(SecurityView::epssShort)
                                                        .orElse(""),
                                                epssWidth - 1) + " ",
                                theme.label()));
                    }
                }
                // The same columns: the rule for the package, the tool for the ecosystem, the place for the manifest
                case CodeScanningAlert scanning -> {
                    spans.add(Span.styled(fit(scanning.ruleId(), packageWidth - 1) + " ", Style.EMPTY.bold()));
                    if (ecosystemWidth > 0) {
                        spans.add(Span.styled(fit(scanning.toolName(), ecosystemWidth - 1) + " ", theme.label()));
                    }
                    if (manifestWidth > 0) {
                        spans.add(
                                Span.styled(fit(scanning.instance().place(), manifestWidth - 1) + " ", theme.label()));
                    }
                }
                // The kind of secret, its provider and the first place it was found; never the secret
                case SecretScanningAlert secret -> {
                    spans.add(Span.styled(fit(secret.typeName(), packageWidth - 1) + " ", Style.EMPTY.bold()));
                    if (ecosystemWidth > 0) {
                        spans.add(Span.styled(fit(secret.provider(), ecosystemWidth - 1) + " ", theme.label()));
                    }
                    if (manifestWidth > 0) {
                        String place = secret.firstLocation()
                                .map(SecretScanningAlert.Location::place)
                                .orElse("");
                        spans.add(Span.styled(fit(place, manifestWidth - 1) + " ", theme.label()));
                    }
                }
                // The GHSA identifier for the package, the state for the ecosystem, the CVE for the manifest
                case SecurityAdvisory advisory -> {
                    spans.add(Span.styled(fit(advisory.ghsaId(), packageWidth - 1) + " ", Style.EMPTY.bold()));
                    if (ecosystemWidth > 0) {
                        spans.add(Span.styled(
                                fit(advisory.state(), ecosystemWidth - 1) + " ", advisoryStateStyle(advisory)));
                    }
                    if (manifestWidth > 0) {
                        spans.add(Span.styled(fit(advisory.cveId(), manifestWidth - 1) + " ", theme.label()));
                    }
                    if (reporterWidth > 0) {
                        spans.add(Span.styled(
                                fit(advisory.reporterLabel(), reporterWidth - 1) + " ", view.referenceStyle()));
                    }
                }
            }
            spans.add(Span.raw(fit(alert.summary(), summaryWidth - 1) + " "));
            // An advisory's last change: it keeps changing long after it was opened
            Instant since = alert instanceof SecurityAdvisory advisory ? advisory.updatedAt() : alert.createdAt();
            spans.add(Span.styled(padLeft(age(since, now), ageWidth - 1), theme.label()));
            return view.selectable(spans, selected, inner);
        };
        List<Line> after = new ArrayList<>();
        if (!popup.allRows().isEmpty()) {
            fixesLine(popup).ifPresent(line -> after.add(padded(line)));
            moreAlerts(popup).ifPresent(line -> after.add(padded(line)));
        }
        int room = Math.max(1, height - 2 - 2 - 2 - 3 - (popup.failure().isPresent() && !alerts.isEmpty() ? 1 : 0));
        view.windowed(rows, alerts.size(), alertRow, after, popup.cursor(), room)
                .forEach(row -> elements.add(lineElement(row)));
        if (!alerts.isEmpty()) {
            popup.failure()
                    .ifPresent(message ->
                            elements.add(lineElement(padded(view.failure("Cannot read them again: " + message)))));
        }
        elements.add(lineElement(Line.empty()));
        elements.add(lineElement(popup.selected()
                .map(alert -> padded(line(alertAbout(alert), theme.label())))
                .orElse(Line.empty())));
        String esc = filter.keyword().isEmpty() ? " esc close" : " esc clear";
        String enter = alerts.isEmpty() ? "" : " enter read ·";
        // The widest line that fits: the filter and the kinds, then the link copied, then the bare keys
        List<String> lines = popup.typing()
                ? List.of(
                        " type to filter · tab complete · enter read · esc clear",
                        " type to filter · enter read · esc clear")
                : List.of(
                        enter + (popup.allRows().isEmpty() ? "" : " / filter ·") + " tab kind · o browser · O copy ·"
                                + esc,
                        enter + " r refresh · o browser · O copy ·" + esc,
                        enter + " r refresh · o browser ·" + esc);
        String keys = lines.stream()
                .filter(text -> text.length() <= inner)
                .findFirst()
                .orElse(lines.getLast());
        elements.add(lineElement(
                popup.note().map(note -> padded(view.noteLine(note))).orElseGet(() -> line(keys, theme.label()))));
        return view.popup(" Security ", elements).width(dialogWidth).length(Math.min(height - 2, elements.size() + 2));
    }

    /**
     * The dismissal of an alert ({@code x}), over the security popup: the reasons GitHub takes for its kind, then the
     * comment typed, then, once confirmed, GitHub making it. The confirmation itself is {@link #confirmDialog}.
     */
    Element dismissalDialog(SecurityPopup.Dismissal dismissal, RepoRef repo, int width) {
        int dialogWidth = confirmWidth(width);
        int inner = dialogWidth - 4;
        NumberedAlert alert = dismissal.alert();
        List<Element> rows = new ArrayList<>();
        String about = dismissal.several()
                ? dismissal.alerts().size() + " " + alert.kind().title() + ": " + references(dismissal.alerts())
                : alert.kind().singular() + " " + alert.reference() + ": " + alert.summary();
        wrap(line(about, theme.label()), inner - 1).forEach(row -> rows.add(lineElement(padded(row))));
        rows.add(lineElement(Line.empty()));
        if (dismissal.step() == SecurityPopup.Dismissal.Step.REASON) {
            rows.add(lineElement(padded(Line.from(Span.styled("Why dismiss it?", Style.EMPTY.bold())))));
            List<DismissReason> reasons = dismissal.reasons();
            for (int index = 0; index < reasons.size(); index++) {
                boolean selected = index == dismissal.cursor();
                rows.add(lineElement(view.selectable(
                        List.of(
                                view.marker(selected),
                                Span.raw(reasons.get(index).label())),
                        selected,
                        inner)));
            }
        } else {
            rows.add(lineElement(padded(Line.from(
                    Span.styled("Reason  ", theme.label()),
                    Span.raw(dismissal.reason().label())))));
            String comment = dismissal.comment();
            int room = Math.max(4, inner - 12);
            // The end of a long comment is where the cursor is, so it is the part shown
            String shown = CharWidth.of(comment) > room ? "…" + end(comment, room - 1) : comment;
            boolean typing = dismissal.typing();
            rows.add(lineElement(padded(Line.from(
                    Span.styled("Comment ", theme.label()),
                    typing
                            ? Span.styled(
                                    view.typedText(comment, true, room),
                                    Style.EMPTY.fg(theme.accent()).bold())
                            : comment.isBlank() ? Span.styled("none", theme.label()) : Span.raw(shown)))));
            if (typing) {
                rows.add(lineElement(Line.empty()));
                rows.add(lineElement(line(
                        " Optional, " + comment.codePointCount(0, comment.length()) + "/" + DismissReason.MAX_COMMENT
                                + " characters: GitHub shows it with the alert.",
                        theme.label())));
            }
        }
        if (dismissal.running()) {
            rows.add(lineElement(Line.empty()));
            rows.add(lineElement(padded(view.pending(
                    dismissal.several()
                            ? "Asking GitHub to dismiss them: " + dismissal.done() + " of "
                                    + dismissal.alerts().size() + " done"
                            : "Asking GitHub to dismiss it"))));
        }
        if (dismissal.finishedWithFailures()) {
            int total = dismissal.alerts().size();
            rows.add(lineElement(Line.empty()));
            rows.add(lineElement(padded(Line.from(
                    Span.styled("! ", Style.EMPTY.fg(theme.warning()).bold()),
                    Span.raw("Dismissed " + (total - dismissal.failures().size()) + " of " + total + "; GitHub refused "
                            + dismissal.failures().size() + ":")))));
            dismissal
                    .failures()
                    .forEach(refusal -> wrap(line("  " + refusal, theme.label()), inner - 1)
                            .forEach(row -> rows.add(lineElement(padded(row)))));
        }
        return view.popup(" Dismiss in " + repo.fullName() + " ", rows)
                .width(dialogWidth)
                .length(rows.size() + 2);
    }

    /** How many alerts may be named before the rest is counted: {@code #5, #6, #7, #8, #9 and 7 more}. */
    private static final int NAMED_ALERTS = 5;

    /** The first few alerts' numbers, then how many more: {@code #5, #6, #7, #8, #9 and 7 more}. */
    static String references(List<NumberedAlert> alerts) {
        String named = alerts.stream()
                .limit(NAMED_ALERTS)
                .map(NumberedAlert::reference)
                .collect(Collectors.joining(", "));
        return alerts.size() > NAMED_ALERTS ? named + " and " + (alerts.size() - NAMED_ALERTS) + " more" : named;
    }

    /** The question the confirmation of a dismissal asks: the repository, the alert, its kind, the reason and comment. */
    static String dismissalQuestion(RepoRef repo, SecurityPopup.Dismissal dismissal) {
        NumberedAlert alert = dismissal.alert();
        if (dismissal.several()) {
            String kinds = alert.kind() == SecurityKind.DEPENDABOT
                    ? alert.kind().title()
                    : alert.kind().title().toLowerCase(Locale.ROOT);
            return "Dismiss " + dismissal.alerts().size() + " " + kinds + " of " + repo.fullName() + " as \u201c"
                    + dismissal.reason().label() + "\u201d"
                    + dismissal
                            .note()
                            .map(note -> ", with the comment \u201c" + note + "\u201d")
                            .orElse(", with no comment")
                    + "? " + references(dismissal.alerts());
        }
        String kind = alert.kind() == SecurityKind.DEPENDABOT
                ? alert.kind().singular()
                : alert.kind().singular().toLowerCase(Locale.ROOT);
        return "Dismiss the " + kind + " " + alert.reference() + " in " + repo.fullName()
                + " as \u201c"
                + dismissal.reason().label() + "\u201d"
                + dismissal
                        .note()
                        .map(note -> ", with the comment \u201c" + note + "\u201d")
                        .orElse(", with no comment")
                + "?";
    }

    /**
     * The question the confirmation of a reopening asks: the kind, the number, the repository and how it was closed,
     * never a secret's resolution comment.
     */
    static String reopenQuestion(RepoRef repo, NumberedAlert alert) {
        String kind = alert.kind() == SecurityKind.DEPENDABOT
                ? alert.kind().singular()
                : alert.kind().singular().toLowerCase(Locale.ROOT);
        Optional<String> how = switch (alert) {
            case DependabotAlert dependabot -> dependabot.closure().map(closure -> closedWords(closure, alert));
            case CodeScanningAlert scanning -> scanning.closure().map(closure -> closedWords(closure, alert));
            case SecretScanningAlert secret ->
                secret.resolution()
                        .map(resolution -> "resolved as \u201c" + resolution.label() + "\u201d"
                                + (resolution.by().isBlank() ? "" : " by " + resolution.by()));
        };
        return "Reopen the " + kind + " " + alert.reference() + " in " + repo.fullName() + ", "
                + how.orElse(alert.state().replace('_', '-')) + "?";
    }

    private static String closedWords(AlertClosure closure, NumberedAlert alert) {
        return "dismissed"
                + (closure.reason().isBlank() ? "" : " as \u201c" + closure.reasonLabel(alert.kind()) + "\u201d")
                + (closure.by().isBlank() ? "" : " by " + closure.by());
    }

    /** The width of the column of an advisory's GHSA identifier, which has 19 characters, and a space. */
    private static final int ADVISORY_ID = 20;

    /** A published advisory is public, one in triage or a draft still private, a closed or withdrawn one over. */
    private Style advisoryStateStyle(SecurityAdvisory advisory) {
        return switch (advisory.state()) {
            case "published" -> Style.EMPTY.fg(theme.success());
            case "triage", "draft" -> Style.EMPTY.fg(theme.warning());
            default -> theme.label();
        };
    }

    /**
     * A kind's tab: the one shown in the accent, one GitHub refused (turned off, no permission) dimmed once read, so Tab
     * shows at a glance which kinds work, the others plain.
     */
    private Style tabStyle(SecurityPopup popup, SecurityKind kind) {
        if (kind == popup.kind()) {
            return Style.EMPTY.fg(theme.accent()).bold();
        }
        return popup.choices().refused().contains(kind) ? theme.label() : Style.EMPTY;
    }

    /**
     * How many alerts were read: {@code 40 open}, or with the closed ones {@code 12 open, 30 closed}, a {@code +} when
     * GitHub has more; the advisories are counted {@code in all}.
     */
    private static String alertCount(List<SecurityAlert> all, boolean closed, boolean more, SecurityKind kind) {
        String plus = more ? "+" : "";
        if (!kind.openOnly()) {
            return all.size() + plus + " in all";
        }
        if (!closed) {
            return all.size() + plus + " open";
        }
        long open = all.stream().filter(alert -> alert.state().equals("open")).count();
        return open + " open, " + (all.size() - open) + plus + " closed";
    }

    /**
     * The row under the last alert read when GitHub has more: the next page is on its way, or reaching the end reads it,
     * or why it could not be read. Nothing once the last page is read.
     */
    private Optional<Line> moreAlerts(SecurityPopup popup) {
        SecurityPopup.Paging paging = popup.paging();
        String noun = popup.kind().title();
        if (paging.growing() != 0) {
            return Optional.of(view.pending("Reading more " + noun));
        }
        if (paging.failure().isPresent()) {
            return Optional.of(
                    view.warning("Cannot read more: " + paging.failure().get() + " · r reads again"));
        }
        if (!paging.more() || paging.reading()) {
            return Optional.empty();
        }
        return Optional.of(line("↓ reads more " + noun, theme.label()));
    }

    /** While {@code has:fix} waits for GitHub to say which alerts have a fixing pull request, or why it could not. */
    private Optional<Line> fixesLine(SecurityPopup popup) {
        if (!SecurityFilter.asksForFixes(popup.filter().keyword())) {
            return Optional.empty();
        }
        if (popup.fixes().requestId() != 0) {
            return Optional.of(view.pending("Asking GitHub which alerts have a fixing pull request"));
        }
        return popup.fixes()
                .failure()
                .map(message -> view.warning("Cannot tell which alerts have a fixing pull request: " + message));
    }

    /** The line under the alerts about the one under the cursor: where it is and which advisory it comes from. */
    private static String alertAbout(SecurityAlert alert) {
        String about = switch (alert) {
            case DependabotAlert dependabot ->
                Stream.of(
                                dependabot.manifest(),
                                dependabot.scope(),
                                dependabot.relationship(),
                                dependabot.ghsaId(),
                                dependabot.cveId().orElse(""))
                        .filter(part -> !part.isBlank())
                        .collect(Collectors.joining(" · "));
            case CodeScanningAlert scanning ->
                Stream.of(scanning.instance().place(), scanning.instance().shortRef(), scanning.tool())
                        .filter(part -> !part.isBlank())
                        .collect(Collectors.joining(" · "));
            case SecretScanningAlert secret ->
                Stream.of(
                                secret.secretType(),
                                secret.generic() ? "generic" : "",
                                secret.firstLocation()
                                        .map(SecretScanningAlert.Location::place)
                                        .orElse(""),
                                secret.bypass()
                                        .map(bypass ->
                                                bypass.by().isBlank() ? "bypassed" : "bypassed by " + bypass.by())
                                        .orElse(""))
                        .filter(part -> !part.isBlank())
                        .collect(Collectors.joining(" · "));
            // Every person credited with their part comes first: "reporter @alice · finder @bob"
            case SecurityAdvisory advisory ->
                Stream.of(
                                Stream.of(advisory.reportedPrivately() ? "reported privately" : ""),
                                creditWords(advisory).stream(),
                                Stream.of(advisory.cveId(), advisory.state()),
                                advisory.vulnerabilities().stream().map(SecurityAdvisory.Vulnerability::packageLabel))
                        .flatMap(part -> part)
                        .filter(part -> !part.isBlank())
                        .collect(Collectors.joining(" · "));
        };
        return alert.reference() + (about.isEmpty() ? "" : " · " + about);
    }

    /**
     * Each person an advisory credits with their part, as the line under the list names them: {@code reporter @alice};
     * the author of a private report when nobody is credited.
     */
    private static List<String> creditWords(SecurityAdvisory advisory) {
        if (advisory.credits().isEmpty()) {
            return advisory.reporters().stream()
                    .map(login -> "reporter @" + login)
                    .toList();
        }
        return advisory.credits().stream()
                .filter(credit -> !credit.login().isBlank())
                .map(credit -> (credit.type().isBlank() ? "credit" : credit.typeLabel()) + " @" + credit.login())
                .toList();
    }

    /** An EPSS rating in a column: {@code 0.4%}, {@code <0.1%} for a smaller one. */
    static String epssShort(DependabotAlert.Epss epss) {
        double percent = epss.percent();
        return percent < 0.05 ? "<0.1%" : String.format(Locale.ROOT, "%.1f%%", percent);
    }

    /** An EPSS rating in full: {@code EPSS 0.42% · 73rd percentile}. */
    static String epssLong(DependabotAlert.Epss epss) {
        double percent = epss.percent();
        String chance = percent < 0.005 ? "<0.01%" : String.format(Locale.ROOT, "%.2f%%", percent);
        if (epss.percentile() < 0) {
            return "EPSS " + chance;
        }
        int rank = (int) Math.floor(epss.percentile() * 100);
        return "EPSS " + chance + " · " + ordinal(rank) + " percentile";
    }

    /** {@code 1st}, {@code 2nd}, {@code 3rd}, {@code 11th}, {@code 73rd}. */
    private static String ordinal(int number) {
        int tens = number % 100;
        String suffix = tens >= 11 && tens <= 13
                ? "th"
                : switch (number % 10) {
                    case 1 -> "st";
                    case 2 -> "nd";
                    case 3 -> "rd";
                    default -> "th";
                };
        return number + suffix;
    }

    /** Every severity carries a symbol, so it reads without colour. */
    private static String severitySymbol(AlertSeverity severity) {
        return switch (severity) {
            case CRITICAL, HIGH -> "✗";
            case MEDIUM -> "!";
            case LOW, UNKNOWN -> "·";
        };
    }

    private Style severityStyle(AlertSeverity severity) {
        return switch (severity) {
            case CRITICAL -> Style.EMPTY.fg(theme.error()).bold();
            case HIGH -> Style.EMPTY.fg(theme.error());
            case MEDIUM -> Style.EMPTY.fg(theme.warning());
            case LOW, UNKNOWN -> theme.label();
        };
    }

    /**
     * One alert read in full: its facts, the pull request that fixes it, then its description, which the arrows
     * scroll.
     */
    private Element alertDialog(
            SecurityPopup.AlertPage page, CommentText.Links links, RepoWork work, int width, int height, Instant now) {
        SecurityAlert alert = page.alert();
        int inner = readerWidth(width) - 4;
        List<Line> facts = switch (alert) {
            case DependabotAlert dependabot -> dependabotFacts(dependabot, page, inner, now);
            case CodeScanningAlert scanning -> codeScanningFacts(scanning, inner, now);
            case SecretScanningAlert secret -> secretScanningFacts(secret, inner, now);
            case SecurityAdvisory advisory -> advisoryFacts(advisory, inner, now);
        };
        List<Element> elements = new ArrayList<>();
        List<Line> top = new ArrayList<>(facts);
        while (top.size() < factRows(alert)) {
            top.add(Line.empty());
        }
        top.subList(factRows(alert), top.size()).clear();
        top.forEach(line -> elements.add(lineElement(line)));
        String description = SecurityModel.alertDescription(alert, inner);
        List<CommentText.Row> rows = CommentText.layout(description, inner, links);
        Optional<CommentText.Link> chosen = new LinkedText(LinkedText.alertPlace(alert), rows).chosen(work.link());
        TextSearch search = work.textSearch();
        String place = LinkedText.alertPlace(alert);
        Map<Integer, List<TextSearch.Piece>> found = TextSearch.marked(rows, search.marks(place, ""));
        int visible = alertTextRows(height, alert);
        int start = Clamp.to(page.scroll(), rows.size() - visible);
        int end = Math.min(rows.size(), start + visible);
        List<Line> text = new ArrayList<>();
        if (page.reading() && description.isBlank()) {
            text.add(padded(view.pending("Asking GitHub for the rule's help")));
        } else {
            if (page.reading()) {
                text.add(padded(view.pending("Asking GitHub for the whole alert")));
            }
            if (rows.isEmpty()) {
                text.add(line(" No description.", theme.label()));
            }
            for (int index = start; index < end; index++) {
                text.add(indented(view.found(view.markedSpans(rows.get(index), chosen, index), found.get(index))));
            }
        }
        elements.add(lines(text, visible));
        String position = rows.size() > visible ? " · %d–%d of %d".formatted(start + 1, end, rows.size()) : "";
        String enter = alertEnter(page).map(label -> " enter " + label + " ·").orElse("");
        // O copy where it fits, so Esc's way back is never cut
        String withCopy = enter + " ↑↓ scroll · o browser · O copy · esc back" + position;
        String keys = withCopy.length() <= readerWidth(width) - 4
                ? withCopy
                : enter + " ↑↓ scroll · o browser · esc back" + position;
        elements.add(lineElement(view.searchLine(search, place, rows, inner)
                .orElseGet(() -> page.note()
                        .map(note -> padded(view.noteLine(note)))
                        .orElseGet(() -> line(withFind(keys, inner), theme.label())))));
        String title = alert.kind().singular() + " " + alert.reference();
        return view.popup(" " + title + " ", elements).width(readerWidth(width)).length(height - 2);
    }

    private List<Line> dependabotFacts(DependabotAlert alert, SecurityPopup.AlertPage page, int inner, Instant now) {
        List<Line> facts = new ArrayList<>();
        Style key = theme.label();
        String ecosystem = alert.ecosystem().isBlank() ? "" : " (" + alert.ecosystem() + ")";
        facts.add(padded(Line.from(
                Span.styled(
                        severitySymbol(alert.severity()) + " "
                                + alert.severity().label(),
                        severityStyle(alert.severity())),
                Span.styled(" · ", key),
                Span.styled(alert.packageName(), Style.EMPTY.bold()),
                Span.styled(ecosystem + " · " + alert.state() + " · opened " + ago(alert.createdAt(), now), key))));
        facts.add(padded(line(fit(alert.summary(), inner).stripTrailing(), Style.EMPTY.bold())));
        List<String> ids = new ArrayList<>(alert.ids());
        alert.epss().map(SecurityView::epssLong).ifPresent(ids::add);
        alert.cvss()
                .map(cvss -> "CVSS " + String.format(Locale.ROOT, "%.1f", cvss.score())
                        + (cvss.vector().isBlank() ? "" : " " + cvss.vector()))
                .ifPresent(ids::add);
        facts.add(padded(line(ids.isEmpty() ? "No identifier" : String.join(" · ", ids), key)));
        facts.add(padded(Line.from(
                Span.styled(pad("Vulnerable", 12), key),
                Span.raw(alert.vulnerableRange().isBlank() ? "unknown" : alert.vulnerableRange()),
                Span.styled("   Patched ", key),
                alert.patchedVersion()
                        .map(version -> Span.styled(version, Style.EMPTY.fg(theme.success())))
                        .orElseGet(() -> Span.styled("no fix yet", Style.EMPTY.fg(theme.warning()))))));
        facts.add(padded(Line.from(
                Span.styled(pad("Manifest", 12), key),
                Span.styled(alert.manifest(), Style.EMPTY.fg(theme.reference())),
                Span.styled(
                        Stream.of(alert.scope(), alert.relationship())
                                .filter(part -> !part.isBlank())
                                .map(part -> " · " + part)
                                .collect(Collectors.joining()),
                        key))));
        List<Span> fix = new ArrayList<>();
        fix.add(Span.styled(pad("Fix", 12), key));
        fix.addAll(fixSpans(page));
        facts.add(padded(Line.from(fix)));
        alert.closure().ifPresent(closure -> facts.add(closureLine(closure, alert.kind(), inner, now)));
        return facts;
    }

    /**
     * How a Dependabot or code scanning alert was closed, under its facts: {@code Dismissed  Risk is tolerable to this
     * project · by octocat 3d ago}, or {@code Fixed  2d ago}. Its comment opens the text under them.
     */
    private Line closureLine(AlertClosure closure, SecurityKind kind, int inner, Instant now) {
        boolean auto = closure.state().equals("auto_dismissed");
        String label = auto
                ? "Dismissed"
                : closure.state().substring(0, 1).toUpperCase(Locale.ROOT)
                        + closure.state().substring(1);
        List<String> words = new ArrayList<>();
        if (auto) {
            words.add("by Dependabot itself");
        }
        if (!closure.reason().isBlank()) {
            words.add(closure.reasonLabel(kind));
        }
        String when = (closure.by().isBlank() ? "" : "by " + closure.by() + " ")
                + (closure.at().equals(Instant.EPOCH) ? "" : ago(closure.at(), now));
        if (!when.isBlank()) {
            words.add(when.strip());
        }
        return padded(Line.from(
                Span.styled(pad(label, 12), theme.label()),
                Span.raw(
                        fit(words.isEmpty() ? closure.stateLabel() : String.join(" · ", words), Math.max(1, inner - 12))
                                .stripTrailing())));
    }

    /** Whether x dismisses {@code alert}: an open alert of the three numbered kinds. */
    static boolean dismissable(SecurityAlert alert) {
        return alert instanceof NumberedAlert && alert.state().equals("open");
    }

    /** Opened from the inbox, Esc on the list goes back there, and its hint says so. */
    private static List<KeyMap.Hint> backToInbox(SecurityPopup security, List<KeyMap.Hint> hints) {
        if (!security.fromInbox() || security.page().isPresent()) {
            return hints;
        }
        return hints.stream()
                .map(hint ->
                        hint.equals(new KeyMap.Hint("esc", "close")) ? new KeyMap.Hint("esc", "back to inbox") : hint)
                .toList();
    }

    /** What x does to {@code alert}: dismiss an open one, reopen a dismissed or resolved one, else nothing. */
    static Optional<String> alertX(SecurityAlert alert) {
        if (dismissable(alert)) {
            return Optional.of("dismiss");
        }
        return alert instanceof NumberedAlert numbered && SecurityClient.reopenable(numbered)
                ? Optional.of("reopen")
                : Optional.empty();
    }

    /** What Enter does on an alert, when it does something: open the pull request that fixes it, or its file. */
    static Optional<String> alertEnter(SecurityPopup.AlertPage page) {
        return switch (page.alert()) {
            case DependabotAlert _ -> page.fix().flatMap(FixingPull::pull).map(pull -> "pull request");
            case CodeScanningAlert scanning -> scanning.location().map(at -> "file");
            case SecretScanningAlert secret -> secret.firstLocation().map(at -> at.inFile() ? "file" : "location");
            case SecurityAdvisory _ -> Optional.empty();
        };
    }

    /**
     * A repository advisory's facts: its severity, state and dates, its summary, its identifiers and CVSS, its
     * weaknesses, its first vulnerable package, and who wrote, published and is credited with it. The description under
     * them lists every package and every credit.
     */
    private List<Line> advisoryFacts(SecurityAdvisory advisory, int inner, Instant now) {
        List<Line> facts = new ArrayList<>();
        Style key = theme.label();
        int rest = Math.max(1, inner - 12);
        // The state with its own date, then the other dates: "published 10d ago · created 1mo ago"
        String state = advisory.state().isBlank() ? "unknown" : advisory.state();
        Optional<Instant> since = switch (state) {
            case "published" -> advisory.published();
            case "closed", "withdrawn" -> advisory.closed();
            default -> Optional.empty();
        };
        String stated = state + since.map(at -> " " + ago(at, now)).orElse("");
        List<String> dates = new ArrayList<>();
        if (!state.equals("published")) {
            advisory.published().ifPresent(at -> dates.add("published " + ago(at, now)));
        }
        if (!advisory.createdAt().equals(Instant.EPOCH)) {
            dates.add("created " + ago(advisory.createdAt(), now));
        }
        if (!advisory.updatedAt().equals(Instant.EPOCH)) {
            dates.add("updated " + ago(advisory.updatedAt(), now));
        }
        String severity = severitySymbol(advisory.severity()) + " " + advisory.severityLabel();
        int left = Math.max(0, inner - 1 - CharWidth.of(severity) - 3 - CharWidth.of(stated));
        facts.add(padded(Line.from(
                Span.styled(severity, severityStyle(advisory.severity())),
                Span.styled(" · ", key),
                Span.styled(stated, advisoryStateStyle(advisory)),
                Span.styled(
                        fit(dates.stream().map(date -> " · " + date).collect(Collectors.joining()), left)
                                .stripTrailing(),
                        key))));
        facts.add(padded(line(fit(advisory.summary(), inner).stripTrailing(), Style.EMPTY.bold())));
        List<String> ids = new ArrayList<>();
        ids.add(advisory.ghsaId());
        advisory.cve().ifPresent(ids::add);
        advisory.cvss()
                .map(cvss -> "CVSS " + String.format(Locale.ROOT, "%.1f", cvss.score())
                        + (cvss.vector().isBlank() ? "" : " " + cvss.vector()))
                .ifPresent(ids::add);
        facts.add(padded(line(fit(String.join(" · ", ids), inner).stripTrailing(), key)));
        facts.add(padded(Line.from(
                Span.styled(pad("Weaknesses", 12), key),
                Span.raw(fit(
                                advisory.cwes().isEmpty()
                                        ? "none named"
                                        : advisory.cwes().stream()
                                                .map(cwe ->
                                                        cwe.name().isBlank() ? cwe.id() : cwe.id() + " " + cwe.name())
                                                .collect(Collectors.joining(" · ")),
                                rest)
                        .stripTrailing()))));
        List<Span> packages = new ArrayList<>();
        packages.add(Span.styled(pad("Package", 12), key));
        if (advisory.vulnerabilities().isEmpty()) {
            packages.add(Span.raw("none named"));
        } else {
            SecurityAdvisory.Vulnerability first = advisory.vulnerabilities().getFirst();
            int others = advisory.vulnerabilities().size() - 1;
            packages.add(Span.styled(first.packageLabel(), Style.EMPTY.bold()));
            packages.add(
                    Span.raw(" " + (first.vulnerableRange().isBlank() ? "range unknown" : first.vulnerableRange())));
            packages.add(Span.styled(" · patched ", key));
            packages.add(
                    first.patchedVersions().isBlank()
                            ? Span.styled("no fix yet", Style.EMPTY.fg(theme.warning()))
                            : Span.styled(first.patchedVersions(), Style.EMPTY.fg(theme.success())));
            if (others > 0) {
                packages.add(Span.styled(" · " + others + " more", key));
            }
        }
        facts.add(padded(Line.from(packages)));
        List<String> reporters = advisory.reporters();
        facts.add(padded(Line.from(
                Span.styled(pad("Reported by", 12), key),
                Span.styled(
                        fit(
                                        reporters.isEmpty()
                                                ? "nobody credited"
                                                : reporters.stream()
                                                        .map(login -> "@" + login)
                                                        .collect(Collectors.joining(", ")),
                                        rest)
                                .stripTrailing(),
                        view.referenceStyle()),
                Span.styled(advisory.reportedPrivately() ? " · reported privately" : "", key))));
        List<String> people = new ArrayList<>();
        if (!advisory.author().isBlank()) {
            people.add("by " + advisory.author());
        }
        if (!advisory.publisher().isBlank()) {
            people.add("published by " + advisory.publisher());
        }
        if (!advisory.credits().isEmpty()) {
            people.add(advisory.credits().size() + (advisory.credits().size() == 1 ? " credit" : " credits"));
        }
        facts.add(padded(Line.from(
                Span.styled(pad("People", 12), key),
                Span.raw(fit(people.isEmpty() ? "unknown" : String.join(" · ", people), rest)
                        .stripTrailing()))));
        return facts;
    }

    /**
     * A secret scanning alert's facts: the kind of secret, who issues it, whether it still works, whether someone
     * pushed it past push protection, where else it leaked, and how it was closed. Never the secret itself.
     */
    private List<Line> secretScanningFacts(SecretScanningAlert alert, int inner, Instant now) {
        List<Line> facts = new ArrayList<>();
        Style key = theme.label();
        facts.add(padded(Line.from(
                Span.styled(
                        severitySymbol(alert.severity()) + " " + alert.severityLabel(),
                        severityStyle(alert.severity())),
                Span.styled(" · ", key),
                Span.styled(alert.typeName(), Style.EMPTY.bold()),
                Span.styled(" · " + alert.state() + " · opened " + ago(alert.createdAt(), now), key))));
        facts.add(padded(Line.from(
                Span.styled(pad("Type", 12), key),
                Span.raw(fit(
                                (alert.secretType().isBlank() ? "unknown" : alert.secretType())
                                        + (alert.generic() ? " · generic" : ""),
                                Math.max(1, inner - 12))
                        .stripTrailing()))));
        facts.add(padded(Line.from(
                Span.styled(pad("Provider", 12), key),
                Span.raw(alert.provider().isBlank() ? "unknown" : alert.provider()),
                Span.styled("   Validity ", key),
                Span.styled(alert.severityLabel(), severityStyle(alert.severity())),
                Span.styled(
                        alert.updatedAt().equals(Instant.EPOCH) ? "" : "   Updated " + ago(alert.updatedAt(), now),
                        key))));
        facts.add(padded(Line.from(
                Span.styled(pad("Bypassed", 12), key),
                alert.bypass()
                        .map(bypass -> Span.styled(
                                "push protection bypassed"
                                        + (bypass.by().isBlank() ? "" : " by " + bypass.by())
                                        + (bypass.at().equals(Instant.EPOCH) ? "" : " " + ago(bypass.at(), now)),
                                Style.EMPTY.fg(theme.warning())))
                        .orElseGet(() -> Span.raw("no")))));
        List<String> exposure = new ArrayList<>();
        if (alert.publiclyLeaked()) {
            exposure.add("publicly leaked");
        }
        if (alert.multiRepo()) {
            exposure.add("in other repositories");
        }
        facts.add(padded(Line.from(
                Span.styled(pad("Exposure", 12), key),
                exposure.isEmpty()
                        ? Span.raw("this repository only, as far as GitHub knows")
                        : Span.styled(String.join(" · ", exposure), Style.EMPTY.fg(theme.error())))));
        alert.resolution()
                .ifPresent(resolution -> facts.add(padded(Line.from(
                        Span.styled(pad("Resolved", 12), key),
                        Span.raw(resolution.label()
                                + (resolution.by().isBlank() ? "" : " by " + resolution.by())
                                + (resolution.at().equals(Instant.EPOCH) ? "" : " " + ago(resolution.at(), now)))))));
        int places = alert.locations().size();
        facts.add(padded(Line.from(
                Span.styled(pad("Found", 12), key),
                Span.styled(
                        alert.firstLocation()
                                .map(SecretScanningAlert.Location::place)
                                .orElse("no place named"),
                        Style.EMPTY.fg(theme.reference())),
                Span.styled(
                        places > 1 || alert.moreLocations()
                                ? " · " + places + (alert.moreLocations() ? "+" : "") + " places"
                                : "",
                        key))));
        return facts;
    }

    /**
     * A code scanning alert's facts: its severity and rule, the rule's description, the tool and the severities, the
     * weaknesses and tags, where it was last found and what the tool said there.
     */
    private List<Line> codeScanningFacts(CodeScanningAlert alert, int inner, Instant now) {
        List<Line> facts = new ArrayList<>();
        Style key = theme.label();
        facts.add(padded(Line.from(
                Span.styled(
                        severitySymbol(alert.severity()) + " " + alert.severityLabel(),
                        severityStyle(alert.severity())),
                Span.styled(" · ", key),
                Span.styled(alert.ruleId(), Style.EMPTY.bold()),
                Span.styled(" · " + alert.state() + " · opened " + ago(alert.createdAt(), now), key))));
        String summary = alert.summary().isBlank() ? alert.ruleName() : alert.summary();
        facts.add(padded(line(fit(plain(summary), inner).stripTrailing(), Style.EMPTY.bold())));
        List<String> severities = new ArrayList<>();
        if (!alert.ruleSeverity().isBlank()) {
            severities.add("rule " + alert.ruleSeverity().toLowerCase(Locale.ROOT));
        }
        if (!alert.securitySeverity().isBlank()) {
            severities.add("security " + alert.securitySeverity().toLowerCase(Locale.ROOT));
        }
        facts.add(padded(Line.from(
                Span.styled(pad("Tool", 12), key),
                Span.raw(alert.tool().isBlank() ? "unknown" : alert.tool()),
                Span.styled(severities.isEmpty() ? "" : "   Severity ", key),
                Span.raw(String.join(" · ", severities)))));
        List<String> tags = new ArrayList<>(alert.cwes());
        tags.addAll(alert.otherTags());
        facts.add(padded(Line.from(
                Span.styled(pad("Tags", 12), key),
                Span.raw(fit(tags.isEmpty() ? "none" : String.join(" · ", tags), Math.max(1, inner - 12))
                        .stripTrailing()))));
        CodeScanningAlert.Instance at = alert.instance();
        String commit = Commit.shortSha(at.commitSha());
        facts.add(padded(Line.from(
                Span.styled(pad("Location", 12), key),
                Span.styled(at.place().isBlank() ? "no file" : at.place(), Style.EMPTY.fg(theme.reference())),
                Span.styled(
                        Stream.of(at.shortRef(), commit)
                                .filter(part -> !part.isBlank())
                                .map(part -> " · " + part)
                                .collect(Collectors.joining()),
                        key))));
        facts.add(padded(Line.from(
                Span.styled(pad("Message", 12), key),
                Span.raw(messagePreview(alert, inner).stripTrailing()))));
        alert.closure().ifPresent(closure -> facts.add(closureLine(closure, alert.kind(), inner, now)));
        return facts;
    }

    /** A fact as one line: its Markdown marks dropped, as {@link CommentText} drops them, and its lines joined. */
    private static String plain(String text) {
        return CommentText.inline(text.strip().replaceAll("\\s+", " "));
    }

    /** Columns of the message's fact row, after its label. */
    private static int messageRoom(int inner) {
        return Math.max(1, inner - 12);
    }

    /**
     * Whether a code scanning alert's fact row shows its whole message: one line that fits. Otherwise the row shows its
     * start and the description the whole message.
     */
    static boolean messageFits(CodeScanningAlert alert, int inner) {
        String message = SecurityModel.scanningMessage(alert);
        return !message.contains("\n") && CharWidth.of(plain(message)) <= messageRoom(inner);
    }

    private static String messagePreview(CodeScanningAlert alert, int inner) {
        String message = SecurityModel.scanningMessage(alert);
        if (message.isEmpty()) {
            return "none";
        }
        if (messageFits(alert, inner)) {
            return plain(message);
        }
        String first = plain(
                message.lines().filter(line -> !line.isBlank()).findFirst().orElse(""));
        // Cut by hand when the first line fits, so the row still says there is more below
        return CharWidth.of(first) + 2 <= messageRoom(inner) ? first + " …" : fit(first, messageRoom(inner));
    }

    /** The pull request that fixes the alert, the search for it, or why there is none. */
    private List<Span> fixSpans(SecurityPopup.AlertPage page) {
        if (page.fixFailure().isPresent()) {
            return List.of(
                    Span.styled("✗ ", Style.EMPTY.fg(theme.error()).bold()),
                    Span.raw("Cannot look for it: " + page.fixFailure().get()));
        }
        if (page.fix().isEmpty()) {
            return List.of(Span.styled("⋯ Looking for Dependabot's pull request", theme.label()));
        }
        FixingPull fix = page.fix().get();
        if (fix.pull().isEmpty()) {
            return List.of(Span.styled(
                    fix.error()
                            .map(error -> "Dependabot opened none: " + error)
                            .orElse("Dependabot has no pull request for this alert"),
                    theme.label()));
        }
        FixingPull.Pull pull = fix.pull().get();
        Style state = switch (pull.state()) {
            case "open" -> Style.EMPTY.fg(theme.success());
            case "merged" -> Style.EMPTY.fg(theme.merged());
            default -> theme.label();
        };
        return List.of(
                Span.styled("#" + pull.number() + " ", Style.EMPTY.fg(theme.reference())),
                Span.raw(pull.title()),
                Span.styled(" · " + pull.state() + (fix.searched() ? " · found by search" : ""), state));
    }

    /** What the confirmation asks before {@code dismissal} runs: the question, then what GitHub does. */
    List<Line> dismissalLines(RepoRef repo, SecurityPopup.Dismissal dismissal) {
        List<Line> question = new ArrayList<>();
        if (dismissal.reopen()) {
            question.add(view.questionLine(reopenQuestion(repo, dismissal.alert())));
            question.add(line(
                    dismissal.alert() instanceof SecretScanningAlert
                            ? "GitHub lists it as open again. Revoke the secret with its provider: reopening"
                                    + " it does not."
                            : "GitHub lists it as open again; x can dismiss it again.",
                    theme.label()));
        } else {
            question.add(view.questionLine(dismissalQuestion(repo, dismissal)));
            question.add(line(
                    dismissal.alert() instanceof SecretScanningAlert
                            ? "GitHub closes it as resolved; c lists it and x reopens it. The secret stays"
                                    + " valid until it is revoked."
                            : dismissal.several()
                                    ? "GitHub closes them as dismissed, a few at a time; c lists them and x"
                                            + " reopens each."
                                    : "GitHub closes it as dismissed; c lists it and x reopens it.",
                    theme.label()));
        }
        return question;
    }

    /** The keys of the popup, for the step of a dismissal, a filter being typed, a page or the list. */
    static List<KeyMap.Hint> hints(SecurityPopup security) {
        if (security.dismissal().isPresent()) {
            return switch (security.dismissal().get().step()) {
                case REASON -> KeyMap.CHOICE_HINTS_BACK;
                case COMMENT -> KeyMap.DISMISS_COMMENT_HINTS;
                case CONFIRM -> KeyMap.CONFIRM_HINTS;
                case RUNNING -> List.of(new KeyMap.Hint("q", "quit"));
                case DONE -> List.of(new KeyMap.Hint("esc", "close"), new KeyMap.Hint("q", "quit"));
            };
        }
        if (security.typing()) {
            return KeyMap.SECURITY_FILTER_HINTS;
        }
        return backToInbox(
                security,
                security.page().isPresent()
                        ? KeyMap.alertHints(
                                alertEnter(security.page().get()),
                                alertX(security.page().get().alert()))
                        : !security.allRows().isEmpty() && security.rows().isEmpty()
                                ? KeyMap.SECURITY_NO_MATCH_HINTS
                                : !security.allRows().isEmpty()
                                        ? KeyMap.securityHints(
                                                security.kind() != SecurityKind.ADVISORIES,
                                                !security.filter().keyword().isEmpty(),
                                                security.selected().flatMap(SecurityView::alertX))
                                        : KeyMap.SECURITY_EMPTY_HINTS);
    }
}
