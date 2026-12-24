package io.github.jonesbusy.ghluna.github;

/**
 * A pull request's place in a stack of pull requests: the stack's number, the position from the bottom (1 is the pull
 * request closest to the base), how many pull requests the stack holds, and the stack's base branch, the trunk every
 * merge goes into.
 */
public record StackPlace(int stack, int position, int size, String base) {

    public StackPlace {
        if (stack < 1) {
            throw new IllegalArgumentException("A stack number starts at 1: " + stack);
        }
        if (position < 1 || position > size) {
            throw new IllegalArgumentException("Position " + position + " is outside a stack of " + size);
        }
        base = base == null ? "" : base;
    }

    /** Whether the pull request is the bottom one, the only one that targets the base. */
    public boolean bottom() {
        return position == 1;
    }

    /** Whether the pull request is the top one. */
    public boolean top() {
        return position == size;
    }
}
