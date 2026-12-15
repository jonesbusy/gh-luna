package io.github.jonesbusy.ghluna.tui;

/**
 * The order of the repositories inside each group of the picker. {@link #NAME} is the default, so the list's note does
 * not name it. The groups keep their own order, so clones stay on top.
 */
public enum RepoSort {
    NAME("name"),
    PUSHED("recently pushed");

    private final String label;

    RepoSort(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** The order {@code S} goes to. */
    public RepoSort next() {
        return values()[(ordinal() + 1) % values().length];
    }
}
