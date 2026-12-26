package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.DismissReason;
import io.github.jonesbusy.ghluna.github.FixingPull;
import io.github.jonesbusy.ghluna.github.NumberedAlert;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The security alerts of the repository ({@code $}), one {@link SecurityKind} at a time: its open alerts, or every
 * advisory, worst first, then one read in full over them once Enter opened it. GitHub lists them a page at a time:
 * the first page shows at once, and the next one is read as the cursor nears the end of the ones read. The keyword
 * typed after {@code /} narrows the alerts read, each kind keeping its own while the popup is open.
 *
 * @param requestId id of the read of the alerts: an answer with another id is dropped
 * @param alerts empty while GitHub is asked for the first time; a refresh keeps the alerts read until it answers
 * @param paging how far the alerts read reach, and the read of the next page while it runs
 * @param failure why the last read failed
 * @param cursor the alert under the cursor, by its place in {@link #rows()}; a new list keeps it on the same
 *     {@link SecurityAlert#id}
 * @param page the alert read in full, over the list until Esc closes it
 * @param dismissal the dismissal of an open alert ({@code x}) while its reason, its comment and its confirmation
 *     are chosen, and while GitHub makes it
 * @param note what the last dismissal said, under the list; the page has its own
 * @param choices what was chosen for each kind while the popup is open: its keyword
 * @param fixes which Dependabot alerts have a fixing pull request, once {@code has:fix} asked
 */
public record SecurityPopup(
        SecurityKind kind,
        long requestId,
        Optional<List<SecurityAlert>> alerts,
        Paging paging,
        Optional<String> failure,
        int cursor,
        Optional<AlertPage> page,
        Optional<Dismissal> dismissal,
        Optional<AppState.OpenRepo.Note> note,
        Choices choices,
        Fixes fixes)
        implements RepoPopup {

    /** Open ones first, then worst first, then newest first, as GitHub's security tab sorts them. */
    static final Comparator<SecurityAlert> ORDER = Comparator.comparing((SecurityAlert alert) ->
                    alert instanceof NumberedAlert && !alert.state().equals("open"))
            .thenComparing(SecurityAlert::severity)
            .thenComparing(SecurityAlert::createdAt, Comparator.reverseOrder())
            // An alert's number as text: the longer one is the larger
            .thenComparing(alert -> alert.id().length(), Comparator.reverseOrder())
            .thenComparing(SecurityAlert::id, Comparator.reverseOrder());

    /**
     * How far the alerts read reach.
     *
     * @param next the path of GitHub's next page of each list that has more, empty once the last page is read
     * @param reading whether the list is read again and has not answered: no page is added to it meanwhile, since
     *     the answer replaces it
     * @param growing id of the read of the next page while it runs, 0 otherwise
     * @param failure why the next page could not be read; it is not asked again until {@code r}
     */
    record Paging(List<String> next, boolean reading, long growing, Optional<String> failure) {

        static final Paging NONE = new Paging(List.of(), false, 0, Optional.empty());

        static Paging of(SecurityClient.Listed listed) {
            return new Paging(listed.next(), false, 0, Optional.empty());
        }

        /** Whether GitHub holds more alerts than the ones read. */
        boolean more() {
            return !next.isEmpty();
        }

        /** Whether the next page can be asked now. */
        boolean canGrow() {
            return !next.isEmpty() && !reading && growing == 0 && failure.isEmpty();
        }
    }

    /**
     * What was chosen for each kind while the popup is open, so Tab away and back finds it again.
     *
     * @param filters the keyword of each kind; one never typed is empty
     * @param sorts the order of each kind; one never chosen is {@link AlertSort#SEVERITY}
     * @param closed the kinds whose closed alerts are listed too ({@code c})
     * @param marked the alerts of the kind shown marked with {@code space}, by id: Tab to another kind drops them, a
     *     new keyword keeps them
     * @param opened how the popup was opened, when a notification of the inbox opened it
     * @param refused the kinds GitHub refused to list (turned off, no permission): their tabs read dimmed
     * @param copied the identifier {@code y} last copied, so {@code y} again copies an alert's other one
     * @param over the repository tab the popup was opened over: a pull request it opens on the pull requests tab
     *     goes back there when Esc closes it
     */
    record Choices(
            Map<SecurityKind, ListFilter> filters,
            Map<SecurityKind, AlertSort> sorts,
            Set<SecurityKind> closed,
            Set<String> marked,
            Optional<Opened> opened,
            Set<SecurityKind> refused,
            Optional<String> copied,
            Optional<Section> over) {

        static final Choices NONE = new Choices(
                Map.of(), Map.of(), Set.of(), Set.of(), Optional.empty(), Set.of(), Optional.empty(), Optional.empty());

        public Choices {
            filters = Map.copyOf(filters);
            sorts = Map.copyOf(sorts);
            closed = Set.copyOf(closed);
            marked = Set.copyOf(marked);
            opened = opened == null ? Optional.empty() : opened;
            refused = refused == null ? Set.of() : Set.copyOf(refused);
            copied = copied == null ? Optional.empty() : copied;
            over = over == null ? Optional.empty() : over;
        }

        Choices over(Section value) {
            return new Choices(filters, sorts, closed, marked, opened, refused, copied, Optional.of(value));
        }

        /** The choices kept from the popup opened before in the same repository: the kinds GitHub refused. */
        static Choices refusing(Set<SecurityKind> kinds) {
            return new Choices(
                    Map.of(),
                    Map.of(),
                    Set.of(),
                    Set.of(),
                    Optional.empty(),
                    kinds,
                    Optional.empty(),
                    Optional.empty());
        }

        Choices withRefused(SecurityKind kind, boolean value) {
            Set<SecurityKind> next = new HashSet<>(refused);
            if (value) {
                next.add(kind);
            } else {
                next.remove(kind);
            }
            return new Choices(filters, sorts, closed, marked, opened, next, copied, over);
        }

        Choices withCopied(Optional<String> value) {
            return new Choices(filters, sorts, closed, marked, opened, refused, value, over);
        }

        Choices withMarked(Set<String> value) {
            return new Choices(filters, sorts, closed, value, opened, refused, copied, over);
        }

        Choices withOpened(Optional<Opened> value) {
            return new Choices(filters, sorts, closed, marked, value, refused, copied, over);
        }

        Choices withClosed(SecurityKind kind, boolean value) {
            Set<SecurityKind> next = new HashSet<>(closed);
            if (value) {
                next.add(kind);
            } else {
                next.remove(kind);
            }
            return new Choices(filters, sorts, next, marked, opened, refused, copied, over);
        }

        ListFilter filter(SecurityKind kind) {
            return filters.getOrDefault(kind, ListFilter.initial());
        }

        AlertSort sort(SecurityKind kind) {
            return sorts.getOrDefault(kind, AlertSort.SEVERITY);
        }

        Choices withFilter(SecurityKind kind, ListFilter value) {
            Map<SecurityKind, ListFilter> next = new HashMap<>(filters);
            next.put(kind, value);
            return new Choices(next, sorts, closed, marked, opened, refused, copied, over);
        }

        Choices withSort(SecurityKind kind, AlertSort value) {
            Map<SecurityKind, AlertSort> next = new HashMap<>(sorts);
            next.put(kind, value);
            return new Choices(filters, next, closed, marked, opened, refused, copied, over);
        }

        /** The same choices with no keyword being typed and no alert marked: Tab left the kind. */
        Choices stoppedTyping() {
            Map<SecurityKind, ListFilter> next = new HashMap<>();
            filters.forEach((kind, filter) -> next.put(kind, filter.withTyping(false)));
            return new Choices(
                    next, sorts, closed, Set.of(), opened.map(Opened::leftAlert), refused, Optional.empty(), over);
        }
    }

    /**
     * A popup a notification of the inbox opened: Esc on its list goes back to the inbox, and the alert the
     * notification names is opened once the list is read.
     *
     * @param alert the id of the alert to open, until it is opened or Tab leaves its kind
     * @param readRequestId id of the read of that alert alone, when the list's first page does not hold it
     */
    record Opened(Optional<String> alert, long readRequestId) {

        /** The alert was opened, or Tab left its kind: Esc still goes back to the inbox. */
        Opened leftAlert() {
            return new Opened(Optional.empty(), 0);
        }
    }

    /**
     * Which Dependabot alerts have a fixing pull request, looked up only once a keyword asks it ({@code has:fix}):
     * GitHub's list does not say.
     *
     * @param known whether each alert looked up, by its id, has one
     * @param outdated whether the alerts were read again since: what is known filters them until it is asked again
     * @param requestId id of the lookup while it runs, 0 otherwise
     * @param failure why the lookup failed; it is not asked again until {@code r}
     */
    record Fixes(Map<String, Boolean> known, boolean outdated, long requestId, Optional<String> failure) {

        static final Fixes NONE = new Fixes(Map.of(), false, 0, Optional.empty());

        public Fixes {
            known = Map.copyOf(known);
        }

        Fixes asking(long id) {
            return new Fixes(known, outdated, id, Optional.empty());
        }

        /** The alerts are read again: what is known is asked again too, and stays until the answer. */
        Fixes rereading() {
            return new Fixes(known, true, 0, Optional.empty());
        }

        /** The lookup under way lost its answer: it may be asked again. */
        Fixes interrupted() {
            return new Fixes(known, outdated, 0, failure);
        }

        /** Whether the alert {@code id} was looked up since the alerts were read. */
        boolean knows(String id) {
            return !outdated && known.containsKey(id);
        }

        Fixes answered(Map<String, Boolean> found) {
            Map<String, Boolean> next = outdated ? new HashMap<>() : new HashMap<>(known);
            next.putAll(found);
            return new Fixes(next, false, 0, Optional.empty());
        }

        Fixes failed(String message) {
            return new Fixes(known, outdated, 0, Optional.of(message));
        }
    }

    public SecurityPopup {
        alerts = alerts.map(List::copyOf);
        paging = paging == null ? Paging.NONE : paging;
        choices = choices == null ? Choices.NONE : choices;
        fixes = fixes == null ? Fixes.NONE : fixes;
    }

    static SecurityPopup loading(SecurityKind kind, long requestId, Choices choices) {
        return new SecurityPopup(
                kind,
                requestId,
                Optional.empty(),
                Paging.NONE,
                Optional.empty(),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                choices,
                Fixes.NONE);
    }

    /** Whether GitHub holds more alerts than the ones read. */
    boolean more() {
        return paging.more();
    }

    /** The keyword of the kind shown. */
    ListFilter filter() {
        return choices.filter(kind);
    }

    /** Whether the keys type the keyword: not while an alert is read or dismissed. */
    boolean typing() {
        return filter().typing() && page.isEmpty() && dismissal.isEmpty();
    }

    /** Every alert read, before the keyword. */
    List<SecurityAlert> allRows() {
        return alerts.orElse(List.of());
    }

    SecurityPopup withOpened(Optional<Opened> value) {
        return new SecurityPopup(
                kind,
                requestId,
                alerts,
                paging,
                failure,
                cursor,
                page,
                dismissal,
                note,
                choices.withOpened(value),
                fixes);
    }

    /** Whether a notification of the inbox opened the popup: Esc on its list goes back there. */
    boolean fromInbox() {
        return choices.opened().isPresent();
    }

    /** The cursor on the alert {@code id} among the rows, when they hold it. */
    Optional<SecurityPopup> on(String id) {
        int index = rows().stream().map(SecurityAlert::id).toList().indexOf(id);
        return index < 0 ? Optional.empty() : Optional.of(withCursor(index));
    }

    /** The alerts marked with space, by id. */
    Set<String> marked() {
        return choices.marked();
    }

    /** The alerts marked, among the ones read, in the order of the list. */
    List<NumberedAlert> markedAlerts() {
        return allRows().stream()
                .filter(alert -> choices.marked().contains(alert.id()))
                .filter(NumberedAlert.class::isInstance)
                .map(NumberedAlert.class::cast)
                .toList();
    }

    SecurityPopup withMarked(Set<String> value) {
        return new SecurityPopup(
                kind,
                requestId,
                alerts,
                paging,
                failure,
                cursor,
                page,
                dismissal,
                Optional.empty(),
                choices.withMarked(value),
                fixes);
    }

    /** Whether the closed alerts of the kind shown are listed too. */
    boolean closed() {
        return choices.closed().contains(kind);
    }

    /** The closed alerts of the kind shown listed too, or not: the list read is asked again by the caller. */
    SecurityPopup withClosed(boolean value) {
        return new SecurityPopup(
                kind,
                requestId,
                alerts,
                paging,
                failure,
                cursor,
                page,
                dismissal,
                note,
                choices.withClosed(kind, value),
                fixes);
    }

    /** The order of the kind shown. */
    AlertSort sort() {
        return choices.sort(kind);
    }

    /**
     * The alerts the keyword keeps, in the order chosen. Asked by every frame and every key, so a long list is
     * filtered and sorted once until it, the keyword, the order or the fixes known change.
     */
    List<SecurityAlert> rows() {
        return Rows.of(allRows(), filter().keyword(), sort(), fixes.known());
    }

    /** The last rows worked out, by the identity of the alerts and the fixes, the keyword and the order. */
    private static final class Rows {

        private record Entry(
                List<SecurityAlert> alerts,
                String keyword,
                AlertSort sort,
                Map<String, Boolean> fixes,
                List<SecurityAlert> rows) {}

        private static Entry last;

        static synchronized List<SecurityAlert> of(
                List<SecurityAlert> alerts, String keyword, AlertSort sort, Map<String, Boolean> fixes) {
            Entry entry = last;
            if (entry != null
                    && entry.alerts() == alerts
                    && entry.fixes() == fixes
                    && entry.sort() == sort
                    && entry.keyword().equals(keyword)) {
                return entry.rows();
            }
            FilterQuery query = FilterQuery.parse(keyword);
            List<SecurityAlert> kept = query.isEmpty()
                    ? alerts
                    : alerts.stream()
                            .filter(alert -> SecurityFilter.keeps(alert, query, fixes))
                            .toList();
            List<SecurityAlert> rows = sort.sorted(kept);
            last = new Entry(alerts, keyword, sort, fixes, rows);
            return rows;
        }
    }

    /**
     * The kind {@code step} tabs away, Tab moving right and Shift+Tab left, round from the last to the first: its
     * alerts are asked for afresh under {@code id}, with the keyword it had.
     */
    SecurityPopup switched(int step, long id) {
        SecurityKind[] kinds = SecurityKind.values();
        return loading(kinds[Math.floorMod(kind.ordinal() + step, kinds.length)], id, choices.stoppedTyping());
    }

    /**
     * A new read of the first page of the alerts: the ones read stay on screen until it answers, and no later page
     * is added to them meanwhile. What the fixes lookup said is asked again once it does.
     */
    SecurityPopup rereading(long id) {
        return new SecurityPopup(
                kind,
                id,
                alerts,
                new Paging(paging.next(), true, 0, Optional.empty()),
                Optional.empty(),
                cursor,
                page,
                dismissal,
                note,
                choices,
                fixes.rereading());
    }

    /** The first page GitHub listed, sorted; the cursor stays on the alert it was on, when it is still listed. */
    SecurityPopup withAlerts(SecurityClient.Listed listed) {
        return listing(listed.alerts(), Paging.of(listed));
    }

    /** {@code value} sorted in place of the alerts, the cursor on the alert it was on when it is still there. */
    private SecurityPopup listing(List<SecurityAlert> value, Paging next) {
        Optional<String> id = selected().map(SecurityAlert::id);
        SecurityPopup listed = new SecurityPopup(
                kind,
                requestId,
                Optional.of(value.stream().sorted(ORDER).toList()),
                next,
                Optional.empty(),
                cursor,
                page,
                dismissal,
                note,
                choices,
                fixes);
        return listed.anchoredTo(id);
    }

    /** The cursor on the row of the alert {@code id}, else on the same row as far as the rows reach. */
    private SecurityPopup anchoredTo(Optional<String> id) {
        List<SecurityAlert> shown = rows();
        int index = id.map(
                        kept -> shown.stream().map(SecurityAlert::id).toList().indexOf(kept))
                .orElse(-1);
        return withCursor(index >= 0 ? index : Math.min(cursor, Math.max(0, shown.size() - 1)));
    }

    private SecurityPopup withCursor(int value) {
        return new SecurityPopup(
                kind, requestId, alerts, paging, failure, value, page, dismissal, note, choices, fixes);
    }

    /** The kind's list was read: its tab no longer reads refused. */
    SecurityPopup listedFine() {
        return choices.refused().contains(kind) ? withChoices(choices.withRefused(kind, false)) : this;
    }

    /** GitHub refused the kind's first read: its tab reads dimmed from now on. */
    SecurityPopup refusedKind() {
        return alerts.isEmpty() ? withChoices(choices.withRefused(kind, true)) : this;
    }

    SecurityPopup withChoices(Choices value) {
        return new SecurityPopup(kind, requestId, alerts, paging, failure, cursor, page, dismissal, note, value, fixes);
    }

    SecurityPopup withFailure(String message) {
        return new SecurityPopup(
                kind,
                requestId,
                alerts,
                new Paging(paging.next(), false, 0, paging.failure()),
                Optional.of(message),
                cursor,
                page,
                dismissal,
                note,
                choices,
                fixes);
    }

    /**
     * Whether the next page should be read now: GitHub has more, nothing is read already, and the cursor is within
     * {@link Pane#LOOKAHEAD} rows of the end of the alerts the keyword shows.
     */
    boolean wantsMore() {
        return alerts.isPresent() && paging.canGrow() && cursor >= rows().size() - Pane.LOOKAHEAD;
    }

    /** The next page is read under {@code id}. */
    SecurityPopup growing(long id) {
        return new SecurityPopup(
                kind,
                requestId,
                alerts,
                new Paging(paging.next(), false, id, Optional.empty()),
                failure,
                cursor,
                page,
                dismissal,
                note,
                choices,
                fixes);
    }

    /** Whether {@code id} is the read of the next page under way. */
    boolean growsBy(long id) {
        return paging.growing() != 0 && paging.growing() == id;
    }

    /**
     * The next page GitHub listed, for the read {@code id}: its alerts join the ones read, each once, sorted with
     * them, and the cursor stays on its alert. An answer to another read is dropped.
     */
    SecurityPopup grown(long id, SecurityClient.Listed listed) {
        if (!growsBy(id) || alerts.isEmpty()) {
            return this;
        }
        Set<String> read = new HashSet<>();
        List<SecurityAlert> all = new ArrayList<>();
        for (SecurityAlert alert : alerts.get()) {
            if (read.add(alert.id())) {
                all.add(alert);
            }
        }
        listed.alerts().stream().filter(alert -> read.add(alert.id())).forEach(all::add);
        SecurityPopup grown = listing(all, Paging.of(listed));
        return failure.isEmpty() ? grown : grown.withFailure(failure.get());
    }

    /** The next page could not be read: the alerts stay, and the last row says why until {@code r}. */
    SecurityPopup growFailed(long id, String message) {
        if (!growsBy(id)) {
            return this;
        }
        return new SecurityPopup(
                kind,
                requestId,
                alerts,
                new Paging(paging.next(), false, 0, Optional.of(message)),
                failure,
                cursor,
                page,
                dismissal,
                note,
                choices,
                fixes);
    }

    /** A move clears the note, which was about the alert the cursor left, and ends typing: the keyword stays. */
    SecurityPopup moved(int delta) {
        int last = Math.max(0, rows().size() - 1);
        return new SecurityPopup(
                kind,
                requestId,
                alerts,
                paging,
                failure,
                Math.min(Math.max(cursor + delta, 0), last),
                page,
                dismissal,
                Optional.empty(),
                choices.withFilter(kind, filter().withTyping(false)),
                fixes);
    }

    /** A new keyword starts at the top; the same keyword, typed or not, keeps the cursor. */
    SecurityPopup withFilter(ListFilter value) {
        int next = value.keyword().equals(filter().keyword()) ? cursor : 0;
        return new SecurityPopup(
                kind,
                requestId,
                alerts,
                paging,
                failure,
                next,
                page,
                dismissal,
                Optional.empty(),
                choices.withFilter(kind, value),
                fixes);
    }

    /** A new order keeps the cursor on the alert it was on. */
    SecurityPopup withSort(AlertSort value) {
        Optional<String> id = selected().map(SecurityAlert::id);
        return new SecurityPopup(
                        kind,
                        requestId,
                        alerts,
                        paging,
                        failure,
                        cursor,
                        page,
                        dismissal,
                        note,
                        choices.withSort(kind, value),
                        fixes)
                .anchoredTo(id);
    }

    /** Whether the keyword asks which alerts have a fixing pull request and some read are not known yet. */
    Optional<List<Integer>> unknownFixes() {
        if (kind != SecurityKind.DEPENDABOT
                || fixes.requestId() != 0
                || fixes.failure().isPresent()
                || !SecurityFilter.asksForFixes(filter().keyword())) {
            return Optional.empty();
        }
        List<Integer> numbers = allRows().stream()
                .filter(alert -> !fixes.knows(alert.id()))
                .filter(NumberedAlert.class::isInstance)
                .map(alert -> ((NumberedAlert) alert).number())
                .toList();
        return numbers.isEmpty() ? Optional.empty() : Optional.of(numbers);
    }

    SecurityPopup withFixes(Fixes value) {
        Optional<String> id = selected().map(SecurityAlert::id);
        return new SecurityPopup(
                        kind, requestId, alerts, paging, failure, cursor, page, dismissal, note, choices, value)
                .anchoredTo(id);
    }

    SecurityPopup withPage(Optional<AlertPage> value) {
        return new SecurityPopup(
                kind, requestId, alerts, paging, failure, cursor, value, dismissal, note, choices, fixes);
    }

    SecurityPopup withDismissal(Optional<Dismissal> value) {
        return new SecurityPopup(
                kind, requestId, alerts, paging, failure, cursor, page, value, Optional.empty(), choices, fixes);
    }

    /** A note under the list, or on the page when one is open. */
    SecurityPopup withNote(AppState.OpenRepo.Note value) {
        if (page.isPresent()) {
            return new SecurityPopup(
                    kind,
                    requestId,
                    alerts,
                    paging,
                    failure,
                    cursor,
                    page.map(open -> open.withNote(Optional.of(value))),
                    dismissal,
                    note,
                    choices,
                    fixes);
        }
        return new SecurityPopup(
                kind, requestId, alerts, paging, failure, cursor, page, dismissal, Optional.of(value), choices, fixes);
    }

    /**
     * The alert {@code x} dismisses: the one on the page, else the one under the cursor. Empty when it is a
     * repository security advisory, which GitHub does not dismiss.
     */
    Optional<NumberedAlert> dismissable() {
        return page.map(AlertPage::alert)
                .or(this::selected)
                .filter(NumberedAlert.class::isInstance)
                .map(NumberedAlert.class::cast);
    }

    /**
     * The dismissal of one open alert ({@code x}): a reason among the ones GitHub takes for its kind, then a comment
     * that may stay empty, then the confirmation, which alone sends it.
     *
     * @param cursor the reason under the cursor, among {@link #reasons()}
     * @param comment what was typed, at most {@link DismissReason#MAX_COMMENT} characters
     * @param requestId id of the dismissal while GitHub makes it, 0 before
     * @param reopen whether it reopens a dismissed or resolved alert instead ({@code x} on a closed one): it goes
     *     straight to its confirmation
     * @param more the other alerts dismissed with it, when several marked ones are dismissed together
     * @param done how many of them GitHub answered, while it makes them
     * @param failures each one GitHub refused, with its number and GitHub's reason
     */
    record Dismissal(
            NumberedAlert alert,
            Step step,
            int cursor,
            String comment,
            long requestId,
            boolean reopen,
            List<NumberedAlert> more,
            int done,
            List<String> failures) {

        /** Where the dismissal is: Esc goes back one step, from the reason it gives up. */
        enum Step {
            REASON,
            COMMENT,
            CONFIRM,
            RUNNING,
            /** Several alerts were dismissed and some were refused: the popup lists why until Esc. */
            DONE
        }

        public Dismissal {
            more = List.copyOf(more);
            failures = List.copyOf(failures);
            cursor = Clamp.index(cursor, DismissReason.of(alert.kind()).size());
        }

        static Dismissal of(NumberedAlert alert) {
            return new Dismissal(alert, Step.REASON, 0, "", 0, false, List.of(), 0, List.of());
        }

        /**
         * The reopening of a dismissed or resolved alert: it takes no reason nor comment, so it starts at its
         * confirmation, and Esc there gives it up.
         */
        static Dismissal reopening(NumberedAlert alert) {
            return new Dismissal(alert, Step.CONFIRM, 0, "", 0, true, List.of(), 0, List.of());
        }

        /**
         * The dismissal of several marked alerts of one kind together: one reason, one comment, one confirmation.
         */
        static Dismissal of(List<NumberedAlert> alerts) {
            return new Dismissal(
                    alerts.getFirst(), Step.REASON, 0, "", 0, false, alerts.subList(1, alerts.size()), 0, List.of());
        }

        /** Every alert dismissed together, the first one first. */
        public List<NumberedAlert> alerts() {
            List<NumberedAlert> all = new ArrayList<>();
            all.add(alert);
            all.addAll(more);
            return List.copyOf(all);
        }

        /** Whether several alerts are dismissed together. */
        public boolean several() {
            return !more.isEmpty();
        }

        /** One alert of several answered: refused for {@code failure}, with its number, when it was. */
        Dismissal counted(Optional<String> failure) {
            List<String> refused = new ArrayList<>(failures);
            failure.ifPresent(refused::add);
            return new Dismissal(alert, step, cursor, comment, requestId, reopen, more, done + 1, refused);
        }

        /** Every alert answered and some were refused: the popup lists them. */
        Dismissal finished() {
            return new Dismissal(alert, Step.DONE, cursor, comment, requestId, reopen, more, done, failures);
        }

        public boolean finishedWithFailures() {
            return step == Step.DONE;
        }

        /** The reasons GitHub takes for the alert's kind, in the order its own menu lists them. */
        public List<DismissReason> reasons() {
            return DismissReason.of(alert.kind());
        }

        public DismissReason reason() {
            return reasons().get(cursor);
        }

        /** The comment sent, when one was typed. */
        public Optional<String> note() {
            String text = comment.strip();
            return text.isEmpty() ? Optional.empty() : Optional.of(text);
        }

        Dismissal moved(int delta) {
            return new Dismissal(alert, step, cursor + delta, comment, requestId, reopen, more, done, failures);
        }

        Dismissal at(Step value) {
            return new Dismissal(alert, value, cursor, comment, 0, reopen, more, done, failures);
        }

        /** Text typed into the comment, on one line, cut at {@link DismissReason#MAX_COMMENT} characters. */
        Dismissal typed(String text) {
            String joined = comment + text.replaceAll("[\\r\\n\\t]", " ");
            int length = joined.codePointCount(0, joined.length());
            if (length > DismissReason.MAX_COMMENT) {
                joined = joined.substring(0, joined.offsetByCodePoints(0, DismissReason.MAX_COMMENT));
            }
            return new Dismissal(alert, step, cursor, joined, requestId, reopen, more, done, failures);
        }

        Dismissal erased() {
            return new Dismissal(
                    alert, step, cursor, AppModel.withoutLast(comment), requestId, reopen, more, done, failures);
        }

        Dismissal started(long id) {
            return new Dismissal(alert, Step.RUNNING, cursor, comment, id, reopen, more, done, failures);
        }

        public boolean typing() {
            return step == Step.COMMENT;
        }

        public boolean proposed() {
            return step == Step.CONFIRM;
        }

        public boolean running() {
            return step == Step.RUNNING;
        }
    }

    Optional<SecurityAlert> selected() {
        List<SecurityAlert> shown = rows();
        return shown.isEmpty()
                ? Optional.empty()
                : Optional.of(shown.get(Math.min(Math.max(cursor, 0), shown.size() - 1)));
    }

    /**
     * Whether an answer with {@code id} is for this popup: the list's read, or the page's read of its alert or
     * search of its fix.
     */
    boolean waitsFor(long id) {
        return id == requestId
                || growsBy(id)
                || choices.opened()
                        .filter(opened -> opened.readRequestId() != 0 && opened.readRequestId() == id)
                        .isPresent()
                || (fixes.requestId() != 0 && fixes.requestId() == id)
                || page.filter(open -> open.fixRequestId() == id || open.readRequestId() == id)
                        .isPresent();
    }

    /**
     * One alert read in full. A Dependabot alert also looks for the pull request that fixes it; a code scanning
     * alert is read alone again, since the list leaves out its rule's help; an advisory shows what the list read.
     *
     * @param scroll the first row of the description shown
     * @param fixRequestId id of the search of the fixing pull request, 0 for an alert that has none to look for
     * @param readRequestId id of the read of the alert alone, 0 once it answered or when there is none
     * @param fix the fixing pull request, or why there is none, once GitHub answered
     * @param fixFailure why the fixing pull request could not be looked for
     * @param note what Enter last said, such as that there is no pull request to open
     */
    record AlertPage(
            SecurityAlert alert,
            int scroll,
            long fixRequestId,
            long readRequestId,
            Optional<FixingPull> fix,
            Optional<String> fixFailure,
            Optional<AppState.OpenRepo.Note> note) {

        /** An alert the list read whole, such as an advisory: nothing more is asked. */
        static AlertPage shown(SecurityAlert alert) {
            return of(alert, 0);
        }

        static AlertPage of(SecurityAlert alert, long fixRequestId) {
            return new AlertPage(alert, 0, fixRequestId, 0, Optional.empty(), Optional.empty(), Optional.empty());
        }

        /** An alert shown from the list while GitHub is asked for all of it under {@code readRequestId}. */
        static AlertPage reading(SecurityAlert alert, long readRequestId) {
            return new AlertPage(alert, 0, 0, readRequestId, Optional.empty(), Optional.empty(), Optional.empty());
        }

        /** The same read asked again under {@code id}: its answer came while the page was hidden, and was dropped. */
        AlertPage rereading(long id) {
            return new AlertPage(alert, scroll, fixRequestId, id, fix, fixFailure, note);
        }

        /** The search of the fixing pull request asked again under {@code id}, for the same reason. */
        AlertPage lookingAgain(long id) {
            return new AlertPage(alert, scroll, id, readRequestId, fix, fixFailure, note);
        }

        /** Whether the read of the alert alone has not answered yet. */
        boolean reading() {
            return readRequestId != 0;
        }

        /** The alert read alone, in place of the one from the list. */
        AlertPage withAlert(SecurityAlert value) {
            return new AlertPage(value, scroll, fixRequestId, 0, fix, fixFailure, note);
        }

        /** The alert could not be read alone: the one from the list stays, and the note says why. */
        AlertPage withReadFailure(String message) {
            return new AlertPage(
                    alert,
                    scroll,
                    fixRequestId,
                    0,
                    fix,
                    fixFailure,
                    Optional.of(AppState.OpenRepo.Note.refused("Cannot read the whole alert: " + message)));
        }

        /** Whether a fixing pull request is looked for: only Dependabot opens one. */
        boolean fixable() {
            return alert instanceof DependabotAlert;
        }

        /** Whether the search of the fixing pull request has not answered yet. */
        boolean lookingForFix() {
            return fixable() && fix.isEmpty() && fixFailure.isEmpty();
        }

        AlertPage scrolledTo(int row, int last) {
            return new AlertPage(alert, Clamp.to(row, last), fixRequestId, readRequestId, fix, fixFailure, note);
        }

        AlertPage withFix(FixingPull value) {
            return new AlertPage(
                    alert, scroll, fixRequestId, readRequestId, Optional.of(value), Optional.empty(), note);
        }

        AlertPage withFixFailure(String message) {
            return new AlertPage(alert, scroll, fixRequestId, readRequestId, fix, Optional.of(message), note);
        }

        AlertPage withNote(Optional<AppState.OpenRepo.Note> value) {
            return new AlertPage(alert, scroll, fixRequestId, readRequestId, fix, fixFailure, value);
        }
    }
}
