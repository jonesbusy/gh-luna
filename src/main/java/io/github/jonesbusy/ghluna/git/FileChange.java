package io.github.jonesbusy.ghluna.git;

/** How a file of a clone differs from the last commit, staged or not, with the letter the file tree shows. */
public enum FileChange {
    ADDED("A"),
    MODIFIED("M"),
    DELETED("D"),
    RENAMED("R"),
    UNTRACKED("U"),
    CONFLICTED("C");

    private final String letter;

    FileChange(String letter) {
        this.letter = letter;
    }

    public String letter() {
        return letter;
    }

    /**
     * The change for a {@code XY} pair of {@code git status --porcelain=v2}, {@code X} for the index and {@code Y} for
     * the working tree. A deletion on either side wins, then a file new to the index.
     */
    static FileChange ofOrdinary(String xy) {
        if (xy.indexOf('D') >= 0) {
            return DELETED;
        }
        return xy.startsWith("A") ? ADDED : MODIFIED;
    }
}
