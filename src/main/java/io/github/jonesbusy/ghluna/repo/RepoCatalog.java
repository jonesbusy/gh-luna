package io.github.jonesbusy.ghluna.repo;

import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Merges local clones and the repositories from GitHub into one list for the picker. Pure: no I/O.
 *
 * <p>Groups, in order: {@code Cloned locally} (every repository with a clone under the scanned folder, so the ones
 * you work on are at the top), then {@code Personal} (the signed-in user's other repositories), then one group per
 * other owner. A repository appears once, in the first group that matches. A clone counts for every GitHub repository
 * its remotes name: a fork's clone is listed under the fork and under its parent.
 */
public final class RepoCatalog {

    public static final String PERSONAL = "Personal";
    public static final String LOCAL_GROUP = "Cloned locally";

    /** Where a repository was found. The picker's groups say it, so the rows do not. */
    public enum Source {
        LOCAL,
        API,
        BOTH
    }

    /**
     * One row of the picker.
     *
     * @param path the local clone, when there is one
     * @param current the clone that gh-luna was started in
     * @param group the heading the row sits under
     * @param cloneGone whether {@code path} is a clone whose remotes name only repositories GitHub answered "not
     *     found" for: only such a clone may be deleted
     */
    public record Entry(
            RepoRef repo,
            Source source,
            Optional<Path> path,
            boolean current,
            String group,
            RepoFlags flags,
            boolean cloneGone) {

        /** A row with no clone to delete. */
        public Entry(RepoRef repo, Source source, Optional<Path> path, boolean current, String group, RepoFlags flags) {
            this(repo, source, path, current, group, flags, false);
        }
    }

    private RepoCatalog() {}

    /**
     * @param locals clones found on disk
     * @param current the repository of the clone gh-luna was started in, if any
     * @param login the signed-in user, or empty when GitHub was not asked or did not answer
     * @param remote repositories from GitHub, may be empty
     */
    public static List<Entry> build(
            List<LocalClone> locals, Optional<RepoRef> current, Optional<String> login, List<RepoRef> remote) {
        return build(locals, current, login, remote, Map.of());
    }

    /** As above, with GitHub's fork and archived flags for each row. */
    public static List<Entry> build(
            List<LocalClone> locals,
            Optional<RepoRef> current,
            Optional<String> login,
            List<RepoRef> remote,
            Map<RepoRef, RepoFlags> flags) {
        return build(locals, current, login, remote, flags, repo -> true);
    }

    /** As above, listing a clone only under the repositories {@code shown} accepts. */
    public static List<Entry> build(
            List<LocalClone> locals,
            Optional<RepoRef> current,
            Optional<String> login,
            List<RepoRef> remote,
            Map<RepoRef, RepoFlags> flags,
            Predicate<RepoRef> shown) {
        Map<RepoRef, Source> sources = new LinkedHashMap<>();
        Map<RepoRef, LocalClone> clones = new LinkedHashMap<>();
        for (LocalClone clone : locals) {
            if (shown.test(clone.repo())) {
                sources.put(clone.repo(), Source.LOCAL);
                clones.put(clone.repo(), clone);
            }
        }
        // A clone that opens on a repository wins over one that only has it as another remote (a colleague's fork)
        for (LocalClone clone : locals) {
            for (RepoRef repo : clone.repos()) {
                if (shown.test(repo) && !clones.containsKey(repo)) {
                    sources.put(repo, Source.LOCAL);
                    clones.put(repo, clone);
                }
            }
        }
        Optional<Path> currentPath = current.map(clones::get).map(LocalClone::path);
        for (RepoRef repo : remote) {
            sources.merge(repo, Source.API, (local, api) -> Source.BOTH);
        }

        List<Entry> entries = new ArrayList<>();
        for (Map.Entry<RepoRef, Source> source : sources.entrySet()) {
            RepoRef repo = source.getKey();
            Optional<LocalClone> clone = Optional.ofNullable(clones.get(repo));
            Optional<Path> path = clone.map(LocalClone::path);
            entries.add(new Entry(
                    repo,
                    source.getValue(),
                    path,
                    current.filter(repo::equals).isPresent() || path.isPresent() && path.equals(currentPath),
                    clone.isPresent() ? LOCAL_GROUP : groupOf(repo, login),
                    flags.getOrDefault(repo, RepoFlags.NONE),
                    clone.map(found -> found.repos().stream()
                                    .allMatch(named -> flags.getOrDefault(named, RepoFlags.NONE)
                                            .gone()))
                            .orElse(false)));
        }
        entries.sort(Comparator.comparing((Entry entry) -> groupRank(entry.group()))
                .thenComparing(Entry::group, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Entry::repo));
        return List.copyOf(entries);
    }

    static String groupOf(RepoRef repo, Optional<String> login) {
        if (login.isEmpty()) {
            return repo.owner();
        }
        return repo.owner().equalsIgnoreCase(login.get()) ? PERSONAL : repo.owner();
    }

    /** Cloned locally first, personal next, other owners last. */
    private static int groupRank(String group) {
        if (LOCAL_GROUP.equals(group)) {
            return 0;
        }
        return PERSONAL.equals(group) ? 1 : 2;
    }
}
