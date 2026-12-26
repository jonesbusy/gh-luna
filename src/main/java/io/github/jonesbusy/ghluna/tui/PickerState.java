package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.RepoCatalog;
import io.github.jonesbusy.ghluna.repo.RepoCatalog.Entry;
import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * State of the repository picker. Holds the raw inputs (clones found, the scope, GitHub's answers, filter, folded
 * groups, cursor, scope dialog). The rows are derived from them, so there is one source of truth.
 *
 * @param root folder that was scanned for clones
 * @param requestId id of the latest load; results of older loads are dropped
 * @param clones the clones on this disk, from the scan of the latest load
 * @param current the repository gh-luna was started in, if any
 * @param scope whose repositories the list shows
 * @param remote GitHub's answer for the scope, empty while the request runs
 * @param owners the signed-in user and their organisations, empty until asked
 * @param context the scope dialog
 * @param filter text typed into the filter
 * @param filtering the filter takes typed text
 * @param folded names of the groups whose repositories are hidden
 * @param cursor index into {@link #rows()}
 * @param gone local clones whose repository GitHub answered "not found" for, in the latest load
 * @param sort the order of the repositories inside each group
 * @param marked repositories marked with space for a change on several at once, at most {@link #MAX_MARKS}
 * @param search what GitHub's repository search found for the filter, shown beside the list while the filter is the
 *     keyword searched
 */
public record PickerState(
        Path root,
        long requestId,
        Clones clones,
        Optional<RepoRef> current,
        RepoScope scope,
        Optional<RepoListing> remote,
        Optional<RepoListing.Owners> owners,
        Context context,
        String filter,
        boolean filtering,
        Set<String> folded,
        int cursor,
        Set<RepoRef> gone,
        RepoSort sort,
        List<RepoRef> marked,
        PickerSearch search) {

    /** The most repositories one change may act on: a bulk change runs one call or one deletion per repository. */
    public static final int MAX_MARKS = 20;

    /**
     * The scope dialog.
     *
     * @param open the dialog is showing
     * @param cursor highlighted option
     * @param slug a login typed by the user, empty when none
     * @param error why the typed login was refused, or empty
     * @param confirmEverything the "load everything" warning is showing
     */
    public record Context(boolean open, int cursor, String slug, String error, boolean confirmEverything) {

        static Context closed() {
            return new Context(false, 0, "", "", false);
        }

        Context withCursor(int value) {
            return new Context(open, value, slug, error, confirmEverything);
        }
    }

    /** One line of the list: a group heading, or a repository. */
    public sealed interface Row {

        /**
         * A group heading.
         *
         * @param group the group name
         * @param count repositories in the group that match the filter
         * @param folded the group's repositories are hidden
         */
        record Header(String group, long count, boolean folded) implements Row {}

        /** A repository. */
        record Item(Entry entry) implements Row {}
    }

    public PickerState {
        folded = Set.copyOf(folded);
        gone = Set.copyOf(gone);
        sort = sort == null ? RepoSort.NAME : sort;
        marked = marked == null ? List.of() : List.copyOf(marked);
        search = search == null ? PickerSearch.NONE : search;
    }

    /**
     * The clones on this disk.
     *
     * @param scanned the folder scan of the latest load has finished
     * @param locals clones found by the scan
     * @param remembered clones made or found since the latest load started, which its scan may have missed
     */
    record Clones(boolean scanned, List<LocalClone> locals, List<LocalClone> remembered) {

        static final Clones NONE = new Clones(false, List.of(), List.of());

        Clones {
            locals = List.copyOf(locals);
            remembered = List.copyOf(remembered);
        }

        Clones rescanning() {
            return new Clones(false, locals, List.of());
        }

        Clones scanned(List<LocalClone> found) {
            List<LocalClone> merged = found;
            for (LocalClone clone : remembered) {
                merged = replacing(merged, clone);
            }
            return new Clones(true, merged, remembered);
        }

        Clones with(LocalClone clone) {
            return new Clones(scanned, replacing(locals, clone), replacing(remembered, clone));
        }

        Clones without(Set<Path> folders) {
            return new Clones(scanned, outside(locals, folders), outside(remembered, folders));
        }

        private static List<LocalClone> replacing(List<LocalClone> list, LocalClone clone) {
            List<LocalClone> next = new ArrayList<>(list);
            next.removeIf(local -> local.repo().equals(clone.repo()));
            next.add(clone);
            return next;
        }

        private static List<LocalClone> outside(List<LocalClone> list, Set<Path> folders) {
            return list.stream()
                    .filter(clone -> !folders.contains(clone.path()))
                    .toList();
        }
    }

    public boolean scanned() {
        return clones.scanned();
    }

    public List<LocalClone> locals() {
        return clones.locals();
    }

    public List<LocalClone> remembered() {
        return clones.remembered();
    }

    static PickerState initial(Path root, Optional<RepoRef> current, RepoScope scope) {
        return new PickerState(
                root,
                0,
                Clones.NONE,
                current,
                scope,
                Optional.empty(),
                Optional.empty(),
                Context.closed(),
                "",
                false,
                Set.of(),
                0,
                Set.of(),
                RepoSort.NAME,
                List.of(),
                PickerSearch.NONE);
    }

    /** A copy to change by name, so no two components can be swapped. */
    private final class Copy {
        Path root = PickerState.this.root;
        long requestId = PickerState.this.requestId;
        Clones clones = PickerState.this.clones;
        Optional<RepoRef> current = PickerState.this.current;
        RepoScope scope = PickerState.this.scope;
        Optional<RepoListing> remote = PickerState.this.remote;
        Optional<RepoListing.Owners> owners = PickerState.this.owners;
        Context context = PickerState.this.context;
        String filter = PickerState.this.filter;
        boolean filtering = PickerState.this.filtering;
        Set<String> folded = PickerState.this.folded;
        int cursor = PickerState.this.cursor;
        Set<RepoRef> gone = PickerState.this.gone;
        RepoSort sort = PickerState.this.sort;
        List<RepoRef> marked = PickerState.this.marked;
        PickerSearch search = PickerState.this.search;

        PickerState made() {
            return new PickerState(
                    root, requestId, clones, current, scope, remote, owners, context, filter, filtering, folded, cursor,
                    gone, sort, marked, search);
        }
    }

    private PickerState copy(Consumer<Copy> change) {
        Copy copy = new Copy();
        change.accept(copy);
        return copy.made();
    }

    public PickerState withLoad(long newRequestId) {
        return copy(next -> {
            next.requestId = newRequestId;
            next.clones = clones.rescanning();
            next.remote = Optional.empty();
            next.context = Context.closed();
            next.cursor = 0;
            next.gone = Set.of();
        });
    }

    /**
     * The list read again after a change made from it: the rows, their marks of a repository GitHub lost and the cursor
     * stay until the answers replace them, so the list neither empties nor jumps to its top meanwhile.
     */
    public PickerState withReload(long newRequestId) {
        return copy(next -> {
            next.requestId = newRequestId;
            next.clones = clones.rescanning();
            next.context = Context.closed();
        });
    }

    /** Without the clones in {@code folders}, deleted from the disk: their rows go before the scan says so. */
    public PickerState withoutClones(Set<Path> folders) {
        return copy(next -> next.clones = clones.without(folders));
    }

    /** The cursor on the repository it was on in {@code before}, when this list still has it. */
    PickerState anchoredTo(PickerState before) {
        Optional<RepoRef> shown = before.selected().map(Entry::repo);
        if (shown.isEmpty()) {
            return this;
        }
        List<Row> rows = rows();
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index) instanceof Row.Item item && item.entry().repo().equals(shown.get())) {
                return index == cursor ? this : withCursor(index);
            }
        }
        return this;
    }

    /** GitHub's "not found" for local clones of this load: their rows say the repository is gone. */
    public PickerState withGone(Set<RepoRef> value) {
        return copy(next -> next.gone = value);
    }

    /** The scan's answer, with the clones remembered since the load started that it did not find yet. */
    public PickerState withLocals(List<LocalClone> found) {
        return copy(next -> next.clones = clones.scanned(found));
    }

    /** A clone made or found here: listed now, and kept when the running scan answers without it. */
    public PickerState withRemembered(LocalClone clone) {
        return copy(next -> next.clones = clones.with(clone));
    }

    public PickerState withRemote(RepoListing listing) {
        // A list read again keeps the full list it had until the last page, rather than growing back page by page
        if (listing instanceof RepoListing.Partial && remote.orElse(null) instanceof RepoListing.Listed) {
            return this;
        }
        return copy(next -> next.remote = Optional.of(listing));
    }

    public PickerState withOwners(RepoListing.Owners found) {
        return copy(next -> next.owners = Optional.of(found));
    }

    public PickerState withContext(Context value) {
        return copy(next -> next.context = value);
    }

    public PickerState withScope(RepoScope value) {
        return copy(next -> {
            next.scope = value;
            next.cursor = 0;
            next.marked = List.of();
        });
    }

    public PickerState withFilter(String value, boolean typing, int newCursor) {
        return copy(next -> {
            next.filter = value;
            next.filtering = typing;
            next.cursor = newCursor;
        });
    }

    public PickerState withFolded(Set<String> value) {
        return copy(next -> next.folded = value);
    }

    public PickerState withCursor(int newCursor) {
        return copy(next -> next.cursor = newCursor);
    }

    /** A new order keeps the cursor on the repository it was on. */
    public PickerState withSort(RepoSort value) {
        Optional<RepoRef> before = selected().map(Entry::repo);
        PickerState next = copy(to -> to.sort = value);
        if (before.isEmpty()) {
            return next;
        }
        List<Row> rows = next.rows();
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index) instanceof Row.Item item && item.entry().repo().equals(before.get())) {
                return next.withCursor(index);
            }
        }
        return next;
    }

    /**
     * Marks or unmarks {@code repo}. A mark past {@link #MAX_MARKS} is refused: the list stays as it was.
     */
    public PickerState toggled(RepoRef repo) {
        List<RepoRef> next = new ArrayList<>(marked);
        if (!next.remove(repo)) {
            if (next.size() >= MAX_MARKS) {
                return this;
            }
            next.add(repo);
        }
        return withMarked(next);
    }

    public PickerState withMarked(List<RepoRef> value) {
        return copy(next -> next.marked = value);
    }

    public boolean isMarked(RepoRef repo) {
        return marked.contains(repo);
    }

    /**
     * What a bulk change acts on: the marked repositories still in the list, in the order they were marked, or the one
     * under the cursor when none is marked. A mark hidden by the filter still counts: the confirmation names each.
     */
    public List<Entry> targets() {
        if (marked.isEmpty()) {
            return selected().stream().toList();
        }
        Map<RepoRef, Entry> byRepo = new LinkedHashMap<>();
        entries().forEach(entry -> byRepo.putIfAbsent(entry.repo(), entry));
        return marked.stream().map(byRepo::get).filter(Objects::nonNull).toList();
    }

    /** Signed-in user, when GitHub has answered. */
    public Optional<String> login() {
        return found().map(RepoListing.Found::login).or(() -> owners.map(RepoListing.Owners::login));
    }

    /** The signed-in user's organisations, empty until GitHub was asked. */
    public List<String> organisations() {
        return owners.map(RepoListing.Owners::organisations).orElse(List.of());
    }

    /** The GitHub answer, when it has an owner and a list (partial or final). */
    public Optional<RepoListing.Found> found() {
        return remote.filter(RepoListing.Found.class::isInstance).map(RepoListing.Found.class::cast);
    }

    /** True while GitHub is still sending pages. */
    public boolean loadingRemote() {
        return remote.isEmpty() || remote.get() instanceof RepoListing.Partial;
    }

    /**
     * The options of the scope dialog, in order: local, personal, starred, each organisation, everything. Local is first
     * because it asks GitHub for nothing, and everything last, after the organisations.
     */
    public List<RepoScope> options() {
        List<RepoScope> options = new ArrayList<>();
        options.add(new RepoScope.Local());
        options.add(new RepoScope.Personal());
        options.add(new RepoScope.Starred());
        owners.ifPresent(found -> found.organisations().forEach(org -> options.add(new RepoScope.Owner(org))));
        options.add(new RepoScope.Everything());
        return options;
    }

    /** The option of the scope dialog under its cursor. */
    RepoScope chosenOption() {
        List<RepoScope> options = options();
        return options.get(Math.clamp(context.cursor(), 0, options.size() - 1));
    }

    /**
     * Every repository, grouped, before the filter. Local clones outside the scope are left out: in the starred scope,
     * the clones of repositories GitHub's list does not hold.
     */
    public List<Entry> entries() {
        Optional<String> who = login();
        List<RepoRef> remoteRepos = found().map(RepoListing.Found::repos).orElse(List.of());
        Set<RepoRef> listed = scope instanceof RepoScope.Starred ? Set.copyOf(remoteRepos) : Set.of();
        Map<RepoRef, RepoFlags> flags =
                new LinkedHashMap<>(found().map(RepoListing.Found::flags).orElse(Map.of()));
        gone.forEach(repo -> flags.merge(repo, RepoFlags.NONE.withGone(), (known, _) -> known.withGone()));
        // Each repository a clone's remotes name is in scope or not on its own, so a clone may show under one of them
        // only
        return RepoCatalog.build(
                locals(),
                current,
                who,
                remoteRepos,
                flags,
                repo -> RepoScope.includes(scope, repo, who) || listed.contains(repo));
    }

    /** The qualifiers {@link #matchesQualifier} knows, suggested while the filter is typed. */
    public static final List<String> QUALIFIERS =
            List.of("owner:", "is:fork", "is:archived", "is:private", "is:public", "is:cloned", "is:gone");

    /** With what GitHub's repository search found, or is finding, for the filter. */
    public PickerState withSearch(PickerSearch value) {
        return copy(next -> next.search = value);
    }

    /**
     * Whether Enter should ask GitHub's repository search for the filter: it is typed, has terms GitHub answers, the
     * scope asks GitHub, and the same search is not already on its way. A filter searched before is searched again.
     */
    public boolean wantsSearch() {
        return filtering
                && !context.open()
                && !(scope instanceof RepoScope.Local)
                && !(remote.orElse(null) instanceof RepoListing.NoToken)
                && PickerSearch.searchable(filter)
                && !(search.answers(filter) && search.isSearching());
    }

    /**
     * The repositories the picker shows: {@link #entries()} narrowed by the filter, a {@link FilterQuery}. Plain words
     * match the full name, case-insensitively; {@code owner:} matches the owner, and {@code is:} takes {@code fork},
     * {@code archived}, {@code private}, {@code public}, {@code cloned} or {@code gone}.
     *
     * <p>Once GitHub's search answered the filter, what it found shows too: GitHub already matched it against the
     * keyword, its description and topics included, so only gh-luna's own terms ({@link PickerSearch#onGitHub}) are
     * checked again. A repository the list holds stays in its group; the others come last, under {@link
     * PickerSearch#GROUP}, in GitHub's order.
     */
    public List<Entry> visible() {
        FilterQuery query = FilterQuery.parse(filter);
        List<Entry> listed = entries();
        List<RepoRef> found = search.reposFor(filter);
        if (found.isEmpty()) {
            return listed.stream()
                    .filter(entry -> query.matches(entry, PickerState::matchesText, PickerState::matchesQualifier))
                    .toList();
        }
        Set<RepoRef> searched = Set.copyOf(found);
        FilterQuery ownTerms = query.only(term -> !PickerSearch.onGitHub(term));
        List<Entry> kept = new ArrayList<>(listed.stream()
                .filter(entry -> query.matches(entry, PickerState::matchesText, PickerState::matchesQualifier)
                        || (searched.contains(entry.repo())
                                && ownTerms.matches(entry, PickerState::matchesText, PickerState::matchesQualifier)))
                .toList());
        Set<RepoRef> held = new HashSet<>();
        listed.forEach(entry -> held.add(entry.repo()));
        Map<RepoRef, RepoFlags> flags = search.found().orElseThrow().flags();
        for (RepoRef repo : found) {
            Entry entry = new Entry(
                    repo,
                    RepoCatalog.Source.API,
                    Optional.empty(),
                    false,
                    PickerSearch.GROUP,
                    flags.getOrDefault(repo, RepoFlags.NONE));
            if (held.add(repo) && ownTerms.matches(entry, PickerState::matchesText, PickerState::matchesQualifier)) {
                kept.add(entry);
            }
        }
        return kept;
    }

    private static boolean matchesText(Entry entry, FilterQuery.Term term) {
        return entry.repo().fullName().toLowerCase(Locale.ROOT).contains(term.text());
    }

    private static Optional<Boolean> matchesQualifier(Entry entry, FilterQuery.Term term) {
        String value = term.value();
        return switch (term.key().orElseThrow()) {
            case "owner" ->
                Optional.of(entry.repo().owner().toLowerCase(Locale.ROOT).contains(value));
            case "is" ->
                switch (value) {
                    case "fork" -> Optional.of(entry.flags().fork());
                    case "archived" -> Optional.of(entry.flags().archived());
                    case "private" -> Optional.of(entry.flags().privateRepo());
                    case "public" -> Optional.of(!entry.flags().privateRepo());
                    case "cloned" -> Optional.of(entry.path().isPresent());
                    case "gone" -> Optional.of(entry.flags().gone());
                    default -> Optional.empty();
                };
            default -> Optional.empty();
        };
    }

    /** When GitHub says the repository was last pushed to, if it was listed. */
    private Optional<Instant> pushed(Entry entry) {
        return found().map(listing -> listing.pushed().get(entry.repo()))
                .or(() -> search.found().map(answer -> answer.pushed().get(entry.repo())));
    }

    /**
     * The lines of the list in order: each group heading, then its repositories unless the group is folded. Groups
     * keep the order of {@link #visible()}, so local clones come first.
     */
    public List<Row> rows() {
        return Rows.of(this);
    }

    /**
     * The last rows worked out, by what they depend on: the view, the hints and the keys offered each ask for them
     * several times while one frame is drawn, and a move of the cursor or a mark changes none of it.
     */
    private static final class Rows {

        private record Laid(PickerState state, List<Row> rows) {}

        private static Laid last;

        static synchronized List<Row> of(PickerState state) {
            Laid laid = last;
            if (laid != null && laid.state().sameRows(state)) {
                return laid.rows();
            }
            List<Row> rows = state.laidOutRows();
            last = new Laid(state, rows);
            return rows;
        }
    }

    /**
     * Whether {@code other} has the same rows: the immutable lists and answers are compared by identity, the rest by
     * value.
     */
    private boolean sameRows(PickerState other) {
        return locals() == other.locals()
                && remote.orElse(null) == other.remote.orElse(null)
                && search == other.search
                && current.equals(other.current)
                && scope.equals(other.scope)
                && owners.equals(other.owners)
                && gone.equals(other.gone)
                && filter.equals(other.filter)
                && folded.equals(other.folded)
                && sort == other.sort;
    }

    private List<Row> laidOutRows() {
        Map<String, List<Entry>> groups = new LinkedHashMap<>();
        for (Entry entry : visible()) {
            groups.computeIfAbsent(entry.group(), group -> new ArrayList<>()).add(entry);
        }
        List<Row> rows = new ArrayList<>();
        if (sort == RepoSort.PUSHED) {
            // Never pushed, or not listed by GitHub: last, in name order
            Comparator<Entry> byPush = Comparator.comparing(
                    (Entry entry) -> pushed(entry).orElse(null), Comparator.nullsLast(Comparator.reverseOrder()));
            groups.values().forEach(entries -> entries.sort(byPush));
        }
        groups.forEach((group, entries) -> {
            boolean isFolded = folded.contains(group);
            rows.add(new Row.Header(group, entries.size(), isFolded));
            if (!isFolded) {
                entries.forEach(entry -> rows.add(new Row.Item(entry)));
            }
        });
        return List.copyOf(rows);
    }

    /** The cursor, kept inside the rows. */
    public int clampedCursor() {
        int size = rows().size();
        return size == 0 ? 0 : Math.min(Math.max(cursor, 0), size - 1);
    }

    /** The row under the cursor. */
    public Optional<Row> cursorRow() {
        List<Row> rows = rows();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(clampedCursor()));
    }

    /** Index of a group's heading in {@link #rows()}, or -1 when the group is not shown. */
    public int headerIndex(String group) {
        List<Row> rows = rows();
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index) instanceof Row.Header header && header.group().equals(group)) {
                return index;
            }
        }
        return -1;
    }

    /** The repository under the cursor, if the cursor is on one (not on a group heading). */
    public Optional<Entry> selected() {
        return cursorRow().filter(Row.Item.class::isInstance).map(row -> ((Row.Item) row).entry());
    }
}
