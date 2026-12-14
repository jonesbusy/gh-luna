package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.RepoCatalog;
import io.github.jonesbusy.ghluna.repo.RepoCatalog.Entry;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * State of the repository picker. Holds the raw inputs (clones found, the scope, GitHub's answers, filter, cursor,
 * scope dialog). The rows are derived from them, so there is one source of truth.
 *
 * @param root folder that was scanned for clones
 * @param requestId id of the latest load; results of older loads are dropped
 * @param scanned the folder scan of the latest load has finished
 * @param locals clones found by the scan
 * @param current the repository gh-luna was started in, if any
 * @param scope whose repositories the list shows
 * @param remote GitHub's answer for the scope, empty while the request runs
 * @param owners the signed-in user and their organisations, empty until asked
 * @param context the scope dialog
 * @param filter text typed into the filter
 * @param filtering the filter takes typed text
 * @param cursor index into {@link #visible()}
 */
public record PickerState(
        Path root,
        long requestId,
        boolean scanned,
        List<LocalClone> locals,
        Optional<RepoRef> current,
        RepoScope scope,
        Optional<RepoListing> remote,
        Optional<RepoListing.Owners> owners,
        Context context,
        String filter,
        boolean filtering,
        int cursor) {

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
    }

    public PickerState {
        locals = List.copyOf(locals);
    }

    static PickerState initial(Path root, Optional<RepoRef> current, RepoScope scope) {
        return new PickerState(
                root,
                0,
                false,
                List.of(),
                current,
                scope,
                Optional.empty(),
                Optional.empty(),
                Context.closed(),
                "",
                false,
                0);
    }

    public PickerState withLoad(long newRequestId) {
        return new PickerState(
                root,
                newRequestId,
                false,
                locals,
                current,
                scope,
                Optional.empty(),
                owners,
                Context.closed(),
                filter,
                filtering,
                0);
    }

    public PickerState withLocals(List<LocalClone> found) {
        return new PickerState(
                root, requestId, true, found, current, scope, remote, owners, context, filter, filtering, cursor);
    }

    public PickerState withRemote(RepoListing listing) {
        return new PickerState(
                root,
                requestId,
                scanned,
                locals,
                current,
                scope,
                Optional.of(listing),
                owners,
                context,
                filter,
                filtering,
                cursor);
    }

    public PickerState withOwners(RepoListing.Owners found) {
        return new PickerState(
                root,
                requestId,
                scanned,
                locals,
                current,
                scope,
                remote,
                Optional.of(found),
                context,
                filter,
                filtering,
                cursor);
    }

    public PickerState withContext(Context value) {
        return new PickerState(
                root, requestId, scanned, locals, current, scope, remote, owners, value, filter, filtering, cursor);
    }

    public PickerState withScope(RepoScope value) {
        return new PickerState(
                root, requestId, scanned, locals, current, value, remote, owners, context, filter, filtering, 0);
    }

    public PickerState withFilter(String value, boolean typing, int newCursor) {
        return new PickerState(
                root, requestId, scanned, locals, current, scope, remote, owners, context, value, typing, newCursor);
    }

    public PickerState withCursor(int newCursor) {
        return new PickerState(
                root, requestId, scanned, locals, current, scope, remote, owners, context, filter, filtering,
                newCursor);
    }

    /** Signed-in user, when GitHub has answered. */
    public Optional<String> login() {
        return found().map(RepoListing.Found::login).or(() -> owners.map(RepoListing.Owners::login));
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
     * The options of the scope dialog, in order: personal, each organisation, everything. The personal option comes
     * first and everything last, after the organisations.
     */
    public List<RepoScope> options() {
        List<RepoScope> options = new ArrayList<>();
        options.add(new RepoScope.Personal());
        owners.ifPresent(found -> found.organisations().forEach(org -> options.add(new RepoScope.Owner(org))));
        options.add(new RepoScope.Everything());
        return options;
    }

    /** Every row, grouped, before the filter. Local clones outside the scope are left out. */
    public List<Entry> entries() {
        Optional<String> who = login();
        List<LocalClone> inScope = locals.stream()
                .filter(clone -> RepoScope.includes(scope, clone.repo(), who))
                .toList();
        List<RepoRef> remoteRepos = found().map(RepoListing.Found::repos).orElse(List.of());
        return RepoCatalog.build(inScope, current, who, remoteRepos);
    }

    /** The rows the picker shows: {@link #entries()} narrowed by the filter, case-insensitively, on the full name. */
    public List<Entry> visible() {
        String needle = filter.toLowerCase(Locale.ROOT);
        return entries().stream()
                .filter(entry -> needle.isEmpty()
                        || entry.repo().fullName().toLowerCase(Locale.ROOT).contains(needle))
                .toList();
    }

    /** The cursor, kept inside the visible rows. */
    public int clampedCursor() {
        int size = visible().size();
        return size == 0 ? 0 : Math.min(Math.max(cursor, 0), size - 1);
    }

    public Optional<Entry> selected() {
        List<Entry> rows = visible();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(clampedCursor()));
    }
}
