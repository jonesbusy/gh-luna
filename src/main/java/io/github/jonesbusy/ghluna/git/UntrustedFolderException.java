package io.github.jonesbusy.ghluna.git;

import java.io.IOException;
import java.util.List;

/** Git was not run: the folder's own configuration or hooks can run a program, and the user has not trusted it. */
public final class UntrustedFolderException extends IOException {

    public UntrustedFolderException(List<String> settings) {
        super(message(settings));
    }

    /** Names what was found and why nothing ran, in one line. */
    public static String message(List<String> settings) {
        return "Git not run: this folder's own git config can run a program or reach outside it ("
                + String.join(", ", settings) + ")";
    }
}
