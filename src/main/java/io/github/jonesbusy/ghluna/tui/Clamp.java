package io.github.jonesbusy.ghluna.tui;

/** Keeps a cursor or a scroll inside a list that may be empty, where {@link Math#clamp} would refuse the bounds. */
final class Clamp {

    private Clamp() {}

    /** {@code value} as an index in a list of {@code size}: 0 when it is empty. */
    static int index(int value, int size) {
        return to(value, size - 1);
    }

    /** {@code value} from 0 to {@code last}: 0 when {@code last} is below 0. */
    static int to(int value, int last) {
        return Math.max(0, Math.min(value, last));
    }
}
