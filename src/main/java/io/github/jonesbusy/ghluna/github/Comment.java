package io.github.jonesbusy.ghluna.github;

import java.time.Instant;

/** A comment in the conversation ({@code inline} false) or on a line of the diff ({@code inline} true). */
public record Comment(String author, Instant createdAt, String body, boolean inline) {}
