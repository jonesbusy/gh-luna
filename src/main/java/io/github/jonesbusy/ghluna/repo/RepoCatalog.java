package io.github.jonesbusy.ghluna.repo;

import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Merges local clones and the repositories from GitHub into one list for the picker. Pure: no I/O.
 *
 * <p>Groups, in order: {@code Cloned locally} (every repository with a clone under the scanned folder, so the ones
 * you work on are at the top), then {@code Personal} (the signed-in user's other repositories), then one group per
 * other owner. A repository appears once, in the first group that matches.
 */
public final class RepoCatalog {

    public static final String PERSONAL = "Personal";
    public static final String LOCAL_GROUP = "Cloned locally";

    /** Where a repository was found. */
    public enum Source {
        LOCAL,
        API,
        BOTH;

        /** Short label for the picker row. */
        public String label() {
            return switch (this) {
                case LOCAL -> "local";
                case API -> "API";
                case BOTH -> "local · API";
            };
        }
    }

    /**
     * One row of the picker.
     *
     * @param path the local clone, when there is one
     * @param current the clone that gh-luna was started in
     * @param group the heading the row sits under
     */
    public record Entry(
            RepoRef repo, Source source, Optional<Path> path, boolean current, String group, RepoFlags flags) {

        public Entry(RepoRef repo, Source source, Optional<Path> path, boolean current, String group) {
            this(repo, source, path, current, group, RepoFlags.NONE);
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
        Map<RepoRef, Source> sources = new LinkedHashMap<>();
        Map<RepoRef, Path> paths = new LinkedHashMap<>();
        for (LocalClone clone : locals) {
            sources.put(clone.repo(), Source.LOCAL);
            paths.put(clone.repo(), clone.path());
        }
        for (RepoRef repo : remote) {
            sources.merge(repo, Source.API, (local, api) -> Source.BOTH);
        }

        List<Entry> entries = new ArrayList<>();
        for (Map.Entry<RepoRef, Source> source : sources.entrySet()) {
            RepoRef repo = source.getKey();
            entries.add(new Entry(
                    repo,
                    source.getValue(),
                    Optional.ofNullable(paths.get(repo)),
                    current.filter(repo::equals).isPresent(),
                    paths.containsKey(repo) ? LOCAL_GROUP : groupOf(repo, login),
                    flags.getOrDefault(repo, RepoFlags.NONE)));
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
