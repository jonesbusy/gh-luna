package io.github.jonesbusy.ghluna.repo;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/** A GitHub repository, identified by owner and name. Immutable and comparable, so it can key a set of repos. */
public record RepoRef(String owner, String name) implements Comparable<RepoRef> {

    /** GitHub allows letters, digits, dots, dashes and underscores in both parts. */
    private static final Pattern PART = Pattern.compile("[A-Za-z0-9._-]{1,100}");

    public RepoRef {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(name, "name");
        if (!PART.matcher(owner).matches() || !PART.matcher(name).matches()) {
            throw new IllegalArgumentException("Not a GitHub repository name: " + owner + "/" + name);
        }
    }

    /** Parses {@code owner/name}, as typed on the command line. */
    public static Optional<RepoRef> parse(String fullName) {
        if (fullName == null) {
            return Optional.empty();
        }
        String[] parts = fullName.strip().split("/", -1);
        if (parts.length != 2) {
            return Optional.empty();
        }
        try {
            return Optional.of(new RepoRef(parts[0], parts[1]));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public String fullName() {
        return owner + "/" + name;
    }

    @Override
    public int compareTo(RepoRef other) {
        int byOwner = owner.compareToIgnoreCase(other.owner);
        return byOwner != 0 ? byOwner : name.compareToIgnoreCase(other.name);
    }

    @Override
    public String toString() {
        return fullName();
    }
}
