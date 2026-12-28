package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.CloudRun;
import io.github.jonesbusy.ghluna.github.CloudRuns;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.stream.Stream;

/**
 * Copilot's work on GitHub, as the agents screen read it last.
 *
 * @param all every row read, those hidden included
 * @param repos the repositories whose reviews are read, the one opened last first: GitHub lists reviews by repository only
 * @param hidden when each row taken off the list had changed last, by {@link CloudRun#key}: it comes back once it changes
 * @param loading whether GitHub is asked now
 * @param failure why the last read is not whole
 */
public record AgentCloud(
        List<CloudRow> all,
        List<RepoRef> repos,
        Map<String, Instant> hidden,
        boolean loading,
        Optional<String> failure) {

    /** How many repositories are asked for their reviews at once: each costs two requests. */
    static final int MAX_REPOS = 5;

    static final AgentCloud NONE = new AgentCloud(List.of(), List.of(), Map.of(), false, Optional.empty());

    public AgentCloud {
        all = List.copyOf(all);
        repos = List.copyOf(repos);
        hidden = Map.copyOf(hidden);
    }

    public List<CloudRow> rows() {
        return all.stream()
                .filter(row -> {
                    Instant seen = hidden.get(row.run().key());
                    return seen == null || row.run().updated().isAfter(seen);
                })
                .toList();
    }

    Optional<CloudRow> row(long id) {
        return all.stream().filter(row -> row.id() == id).findFirst();
    }

    /** The tasks whose pull request is one of {@code items}, by GitHub's own link: never by a title or a branch. */
    List<CloudRow> tasksOn(Set<ItemRef> items) {
        return rows().stream()
                .filter(row -> !row.review()
                        && row.run()
                                .pull()
                                .map(CloudRun.Pull::ref)
                                .filter(items::contains)
                                .isPresent())
                .toList();
    }

    AgentCloud asking(Optional<RepoRef> open) {
        List<RepoRef> next = Stream.concat(open.stream(), repos.stream())
                .distinct()
                .limit(MAX_REPOS)
                .toList();
        return new AgentCloud(all, next, hidden, true, failure);
    }

    /** What GitHub answered. A part it did not give keeps its rows, and a row keeps its id. */
    AgentCloud found(CloudRuns runs, LongSupplier ids) {
        Map<String, Long> known = new HashMap<>();
        all.forEach(row -> known.put(row.run().key(), row.id()));
        List<CloudRun> next = new ArrayList<>();
        runs.tasks().ifPresent(next::addAll);
        runs.reviews().values().forEach(next::addAll);
        all.stream()
                .map(CloudRow::run)
                .filter(run -> run.kind() == CloudRun.Kind.TASK
                        ? runs.tasks().isEmpty()
                        : run.repo()
                                .filter(repo ->
                                        repos.contains(repo) && !runs.reviews().containsKey(repo))
                                .isPresent())
                .forEach(next::add);
        List<CloudRow> rows = next.stream()
                .map(run ->
                        new CloudRow(Optional.ofNullable(known.get(run.key())).orElseGet(ids::getAsLong), run))
                .toList();
        Optional<String> why =
                runs.failures().isEmpty() ? Optional.empty() : Optional.of(String.join(" · ", runs.failures()));
        return new AgentCloud(rows, repos, hidden, false, why);
    }

    /** A page may precede the page holding the selected run. Keep old rows until the read finishes. */
    AgentCloud progress(CloudRuns page, LongSupplier ids) {
        AgentCloud updated = found(page, ids);
        Map<Long, CloudRow> rows = new LinkedHashMap<>();
        all.forEach(row -> rows.put(row.id(), row));
        updated.all.forEach(row -> rows.put(row.id(), row));
        return new AgentCloud(List.copyOf(rows.values()), repos, hidden, true, failure);
    }

    AgentCloud failed(String why) {
        return new AgentCloud(all, repos, hidden, false, Optional.of(why));
    }

    AgentCloud hiding(List<CloudRow> rows) {
        Map<String, Instant> next = new HashMap<>(hidden);
        rows.forEach(row -> next.put(row.run().key(), row.run().updated()));
        return withHidden(next);
    }

    AgentCloud withHidden(Map<String, Instant> value) {
        return new AgentCloud(all, repos, value, loading, failure);
    }
}
