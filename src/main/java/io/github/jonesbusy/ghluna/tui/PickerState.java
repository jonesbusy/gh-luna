package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.RepoCatalog;
import io.github.jonesbusy.ghluna.repo.RepoCatalog.Entry;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * State of the repository picker. Holds the raw inputs (clones found, GitHub's answer, filter, cursor). The rows are
 * derived from them, so there is one source of truth.
 *
 * @param root folder that was scanned for clones
 * @param requestId id of the latest load; results of older loads are dropped
 * @param scanned the folder scan of the latest load has finished
 * @param locals clones found by the scan
 * @param current the repository gh-luna was started in, if any
 * @param remote GitHub's answer, empty while the request runs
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
        Optional<RepoListing> remote,
        String filter,
        boolean filtering,
        int cursor) {

    public PickerState {
        locals = List.copyOf(locals);
    }

    static PickerState initial(Path root, Optional<RepoRef> current) {
        return new PickerState(root, 0, false, List.of(), current, Optional.empty(), "", false, 0);
    }

    /** The GitHub answer, when it has an owner and a list (partial or final). */
    public Optional<RepoListing.Found> found() {
        return remote.filter(RepoListing.Found.class::isInstance).map(RepoListing.Found.class::cast);
    }

    /** True while GitHub is still sending pages. */
    public boolean loadingRemote() {
        return remote.isEmpty() || remote.get() instanceof RepoListing.Partial;
    }

    /** Signed-in user, when GitHub has answered with a list. */
    public Optional<String> login() {
        return found().map(RepoListing.Found::login);
    }

    /** Every row, grouped, before the filter. */
    public List<Entry> entries() {
        List<RepoRef> remoteRepos = found().map(RepoListing.Found::repos).orElse(List.of());
        return RepoCatalog.build(locals, current, login(), remoteRepos);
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
