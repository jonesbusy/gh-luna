package io.github.jonesbusy.ghluna.github;

import java.util.List;
import java.util.Optional;

/**
 * A new issue as the user wrote it, with what its template sets: GitHub drops the labels, the assignees and the type
 * when the user cannot push to the repository.
 */
public record IssueDraft(
        String title, String body, List<String> labels, List<String> assignees, Optional<String> type) {

    public IssueDraft {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("An issue needs a title");
        }
        title = title.strip();
        body = body == null ? "" : body;
        labels = List.copyOf(labels);
        assignees = List.copyOf(assignees);
    }

    /** The draft from {@code template}, with the title and the description the user wrote. */
    public static IssueDraft of(IssueTemplate template, String title, String body) {
        return new IssueDraft(title, body, template.labels(), template.assignees(), template.type());
    }

    /**
     * The issue GitHub created.
     *
     * @param id GitHub's id of the issue, which the sub-issue calls take rather than its number
     * @param typeDropped the type GitHub refused, which the issue was then created without
     */
    public record Created(long id, int number, String url, Optional<String> typeDropped) {}
}
