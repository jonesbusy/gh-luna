package io.github.jonesbusy.ghluna.github;

/**
 * A category of a repository's discussions.
 *
 * @param id GitHub's GraphQL id, which narrows the list to the category
 * @param answerable whether a comment can be marked as the answer there: without it, a discussion is neither answered
 *     nor unanswered
 */
public record DiscussionCategory(String id, String name, boolean answerable) {}
