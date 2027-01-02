package io.github.jonesbusy.ghluna.github;

/** How many pull requests and issues one author has open in one repository. */
public record AuthorCount(int pulls, int issues) {}
