package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * A pull request or an issue GitHub links to the one on screen: an issue the pull request closes when it merges, a pull
 * request that closes the issue, the issue's parent or one of its sub-issues, an issue it is blocked by or blocks, or the
 * issue it was closed as a duplicate of. GitHub links them from a closing keyword in the description or by hand in the
 * sidebar. A bare mention is not a link, but J lists it too: a pull request or an issue that mentions the one on screen,
 * as GitHub's timeline shows it, or one the conversation on screen mentions. The item may live in another repository.
 */
public record Linked(
        WorkItem.Kind kind,
        RepoRef repo,
        int number,
        String title,
        WorkItem.State state,
        String url,
        Relation relation) {

    /** How the item relates to the one on screen. */
    public enum Relation {
        /** An issue the pull request on screen closes. */
        CLOSES,
        /** A pull request that closes the issue on screen. */
        CLOSED_BY,
        /** The parent of the issue on screen. */
        PARENT,
        /** A sub-issue of the issue on screen. */
        SUB_ISSUE,
        /** An issue that blocks the issue on screen. */
        BLOCKED_BY,
        /** An issue the issue on screen blocks. */
        BLOCKING,
        /** The issue the issue on screen was closed as a duplicate of. */
        DUPLICATE_OF,
        /** A pull request or an issue whose conversation mentions the one on screen, from GitHub's timeline. */
        MENTIONED_IN,
        /** A pull request or an issue the description or a comment on screen mentions. */
        MENTIONS
    }

    public Linked {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(repo, "repo");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(relation, "relation");
        title = title == null ? "" : title;
        url = url == null ? "" : url;
    }

    /** A closing link: an issue a pull request closes, or a pull request that closes an issue. */
    public Linked(WorkItem.Kind kind, RepoRef repo, int number, String title, WorkItem.State state, String url) {
        this(kind, repo, number, title, state, url, kind == WorkItem.Kind.ISSUE ? Relation.CLOSES : Relation.CLOSED_BY);
    }

    /**
     * The open items before the closed and merged ones, each relation where it first comes and the order GitHub gave
     * kept otherwise: the work still to do reads first.
     */
    public static List<Linked> openFirst(List<Linked> items) {
        List<Relation> relations =
                items.stream().map(Linked::relation).distinct().toList();
        return items.stream()
                .sorted(Comparator.comparingInt((Linked item) -> relations.indexOf(item.relation()))
                        .thenComparing(item -> item.state() != WorkItem.State.OPEN))
                .toList();
    }

    /**
     * The items of {@code first}, all of them, then each item of {@code then} that is not among them, once: an item
     * {@code first} has keeps the relation it has there.
     */
    public static List<Linked> merged(List<Linked> first, List<Linked> then) {
        Set<String> seen = new HashSet<>();
        first.forEach(item -> seen.add(item.key()));
        List<Linked> items = new ArrayList<>(first);
        then.stream().filter(item -> seen.add(item.key())).forEach(items::add);
        return List.copyOf(items);
    }

    /** The item, whatever its relation: its repository and number. */
    private String key() {
        return repo.fullName().toLowerCase(Locale.ROOT) + "#" + number;
    }

    /** {@code #12} in its own repository, {@code owner/name#12} in another one. */
    public String reference(RepoRef from) {
        return (repo.equals(from) ? "" : repo.fullName()) + "#" + number;
    }
}
