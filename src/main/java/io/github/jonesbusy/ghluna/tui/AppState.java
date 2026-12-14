package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Immutable state of the whole screen.
 *
 * @param screen the picker, or the repository screen
 * @param open the repository on the repository screen
 * @param picker state of the picker, kept while another screen is shown
 * @param helpVisible the help overlay is open
 */
public record AppState(Screen screen, OpenRepo open, PickerState picker, boolean helpVisible) {

    public enum Screen {
        PICKER,
        REPOSITORY
    }

    /** A repository on the repository screen, with its local clone when there is one. */
    public record OpenRepo(RepoRef repo, Optional<Path> path) {}
}
