package io.github.jonesbusy.ghluna.github;

import java.time.Instant;

/** A review on a pull request. {@code state} is GitHub's word: APPROVED, CHANGES_REQUESTED, COMMENTED or DISMISSED. */
public record Review(String author, String state, Instant submittedAt) {}
