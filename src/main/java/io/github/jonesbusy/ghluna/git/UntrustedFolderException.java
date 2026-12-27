package io.github.jonesbusy.ghluna.git;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Git was not run: the folder's own configuration or hooks can run a program, and the user has not trusted it. */
public final class UntrustedFolderException extends IOException {

    private final transient Path folder;

    public UntrustedFolderException(Path folder, List<String> settings) {
        super(message(settings));
        this.folder = folder;
    }

    /** The folder to trust, which may be a worktree of the clone the user is on. */
    public Path folder() {
        return folder;
    }

    /** Names what was found and why nothing ran, in one line. */
    public static String message(List<String> settings) {
        return "Git not run: this folder's own git config can run a program or reach outside it ("
                + String.join(", ", settings) + ")";
    }
}
