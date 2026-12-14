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
 * <p>Groups, in order: {@code Personal} (repositories owned by the signed-in user), one group per owner, then
 * {@code Local clones} for clones that cannot be matched to a signed-in user (when GitHub could not be asked).
 */
public final class RepoCatalog {

    public static final String PERSONAL = "Personal";
    public static final String LOCAL_GROUP = "Local clones";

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
    public record Entry(RepoRef repo, Source source, Optional<Path> path, boolean current, String group) {}

    private RepoCatalog() {}

    /**
     * @param locals clones found on disk
     * @param current the repository of the clone gh-luna was started in, if any
     * @param login the signed-in user, or empty when GitHub was not asked or did not answer
     * @param remote repositories from GitHub, may be empty
     */
    public static List<Entry> build(
            List<LocalClone> locals, Optional<RepoRef> current, Optional<String> login, List<RepoRef> remote) {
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
                    groupOf(repo, login)));
        }
        entries.sort(Comparator.comparing((Entry entry) -> groupRank(entry.group()))
                .thenComparing(Entry::group, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Entry::repo));
        return List.copyOf(entries);
    }

    static String groupOf(RepoRef repo, Optional<String> login) {
        if (login.isEmpty()) {
            return LOCAL_GROUP;
        }
        return repo.owner().equalsIgnoreCase(login.get()) ? PERSONAL : repo.owner();
    }

    /** Personal first, local clones last, owners in between. */
    private static int groupRank(String group) {
        if (PERSONAL.equals(group)) {
            return 0;
        }
        return LOCAL_GROUP.equals(group) ? 2 : 1;
    }
}
