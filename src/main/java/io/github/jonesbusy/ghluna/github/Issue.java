package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * One issue as GitHub reports it. {@code stateReason} is GitHub's word for why it closed: completed, not_planned or
 * duplicate, empty while it is open or when GitHub does not say. {@code body} is the description, in Markdown.
 * {@code labelColors} holds GitHub's colour of each label, as {@code 0xRRGGBB}.
 */
public record Issue(
        RepoRef repo,
        int number,
        String title,
        String author,
        WorkItem.State state,
        String stateReason,
        Instant createdAt,
        String url,
        List<String> assignees,
        List<String> labels,
        String body,
        Map<String, Integer> labelColors) {

    public Issue {
        labelColors = Map.copyOf(labelColors);
        assignees = List.copyOf(assignees);
        labels = List.copyOf(labels);
        stateReason = stateReason == null ? "" : stateReason;
        body = body == null ? "" : body;
    }

    /** An issue whose labels come without GitHub's colours. */
    public Issue(
            RepoRef repo,
            int number,
            String title,
            String author,
            WorkItem.State state,
            String stateReason,
            Instant createdAt,
            String url,
            List<String> assignees,
            List<String> labels,
            String body) {
        this(repo, number, title, author, state, stateReason, createdAt, url, assignees, labels, body, Map.of());
    }

    /** Whether {@code login} is among the assignees. GitHub logins ignore case. */
    public boolean assigned(String login) {
        return assignees.stream().anyMatch(login::equalsIgnoreCase);
    }
}
