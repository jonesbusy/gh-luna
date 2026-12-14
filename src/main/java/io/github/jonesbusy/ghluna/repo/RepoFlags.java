package io.github.jonesbusy.ghluna.repo;

/** What GitHub says about a repository in a list: whether it is a fork, and whether it is archived. */
public record RepoFlags(boolean fork, boolean archived) {

    public static final RepoFlags NONE = new RepoFlags(false, false);

    /** Short words for the picker row, empty when neither applies. Words, not colour, so monochrome keeps them. */
    public String label() {
        if (fork && archived) {
            return "fork · archived";
        }
        return fork ? "fork" : archived ? "archived" : "";
    }
}
