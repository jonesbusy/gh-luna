package io.github.jonesbusy.ghluna.git;

import java.util.List;

/**
 * A line of a clone's file that holds the text searched.
 *
 * @param path the file, relative to the clone
 * @param line the line's number, from 1
 */
public record GrepMatch(String path, int line, String text) {

    /** The lines found, at most as many as were asked for; {@code cut} says git found more. */
    public record Found(List<GrepMatch> matches, boolean cut) {

        public Found {
            matches = List.copyOf(matches);
        }
    }
}
