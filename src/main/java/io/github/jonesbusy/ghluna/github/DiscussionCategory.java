package io.github.jonesbusy.ghluna.github;

/**
 * A category of a repository's discussions.
 *
 * @param id GitHub's GraphQL id, which narrows the list to the category
 * @param answerable whether a comment can be marked as the answer there: without it, a discussion is neither answered
 *     nor unanswered
 * @param description what the category is for; empty when GitHub gives none, and on a discussion's own category
 */
public record DiscussionCategory(String id, String name, boolean answerable, String description) {

    public DiscussionCategory(String id, String name, boolean answerable) {
        this(id, name, answerable, "");
    }
}
