package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.process.Executables;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Opens a GitHub page in the browser of the system. Only {@code https://github.com/} links are passed on, and the command
 * runs without a shell, so a link can never run anything but the browser.
 */
final class Browser {

    static final String GITHUB = "https://github.com/";

    private Browser() {}

    /** Whether a link is a GitHub page with no spaces or control characters in it. */
    static boolean accepts(String url) {
        return url.startsWith(GITHUB) && url.chars().allMatch(c -> c > ' ' && c != 0x7f);
    }

    /** The command that opens {@code url} on the system named {@code osName}, as {@code os.name} reports it. */
    static List<String> command(String osName, String url) {
        String os = osName.toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            // Never searched: Windows would look in the current folder, the clone, first
            return List.of(Executables.system("rundll32"), "url.dll,FileProtocolHandler", url);
        }
        if (os.contains("mac")) {
            return List.of("open", url);
        }
        return List.of("xdg-open", url);
    }

    /** Starts the browser and does not wait for it. Throws when the link is refused or no opener can start. */
    static void open(String url) throws IOException {
        if (!accepts(url)) {
            throw new IllegalArgumentException("Not a GitHub link: " + url);
        }
        new ProcessBuilder(command(System.getProperty("os.name", ""), url))
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();
    }
}
