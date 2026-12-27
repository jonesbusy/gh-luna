package io.github.jonesbusy.ghluna.git;

import java.io.IOException;
import java.util.Optional;

/** A worktree or a branch that a removal of several leaves, by its folder or its name, and why. */
public record Kept(String name, String why) {

    /** The reason with what it is about, for a summary. */
    public String said() {
        return name + ": " + why;
    }

    /** Asked just before each removal, from any thread: why it must not go after all, or nothing. */
    @FunctionalInterface
    public interface Check<T> {
        Optional<String> refusal(T item) throws IOException;
    }
}
