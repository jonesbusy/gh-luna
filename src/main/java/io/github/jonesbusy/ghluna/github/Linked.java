package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * A pull request or an issue GitHub links to the one on screen: an issue the pull request closes when it merges, a pull
 * request that closes the issue, the issue's parent or one of its sub-issues, an issue it is blocked by or blocks, or the
 * issue it was closed as a duplicate of.
 * GitHub links them from a closing
 * keyword in the description or by hand in the sidebar; a bare mention is not a link. The linked item may live in
 * another repository.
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
        DUPLICATE_OF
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

    /** {@code #12} in its own repository, {@code owner/name#12} in another one. */
    public String reference(RepoRef from) {
        return (repo.equals(from) ? "" : repo.fullName()) + "#" + number;
    }
}
