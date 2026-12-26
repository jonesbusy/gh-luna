package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.repo.RepoRef;

/**
 * What a conversation is about, kept with its tab so that it is known again after a restart.
 *
 * @param context such as {@code Issue #12}, or nothing for the repository as a whole
 */
public record AgentSubject(RepoRef repo, String context) {}
