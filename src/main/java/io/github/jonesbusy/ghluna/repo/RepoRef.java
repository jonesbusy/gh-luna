package io.github.jonesbusy.ghluna.repo;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A GitHub repository, identified by owner and name. GitHub ignores case in both, so equality does too: a clone whose
 * remote says {@code Octocat/Hello} is the repository the API calls {@code octocat/hello}.
 */
public record RepoRef(String owner, String name) implements Comparable<RepoRef> {

    /** GitHub allows letters, digits, dots, dashes and underscores in both parts. */
    private static final Pattern PART = Pattern.compile("[A-Za-z0-9._-]{1,100}");

    public RepoRef {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(name, "name");
        // . and .. would change the path of an API call or of a clone; a leading dash reads as a git option
        if (!PART.matcher(owner).matches()
                || !PART.matcher(name).matches()
                || owner.startsWith("-")
                || owner.startsWith(".")
                || name.equals(".")
                || name.equals("..")) {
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
    public boolean equals(Object other) {
        return other instanceof RepoRef that && owner.equalsIgnoreCase(that.owner) && name.equalsIgnoreCase(that.name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(owner.toLowerCase(Locale.ROOT), name.toLowerCase(Locale.ROOT));
    }

    @Override
    public String toString() {
        return fullName();
    }
}
