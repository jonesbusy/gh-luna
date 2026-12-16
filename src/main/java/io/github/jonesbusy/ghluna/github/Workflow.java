package io.github.jonesbusy.ghluna.github;

/**
 * One workflow of a repository.
 *
 * @param path its file, such as {@code .github/workflows/ci.yml}
 * @param state {@code active}, or why it does not run: {@code disabled_manually}, {@code disabled_inactivity}, …
 */
public record Workflow(long id, String name, String path, String state, String url) {

    public boolean active() {
        return "active".equals(state);
    }

    /** The file name alone, which tells two workflows of the same name apart. */
    public String file() {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }
}
