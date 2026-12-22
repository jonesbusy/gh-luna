package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.process.Executables;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Puts a line of text, such as a download link, on the system's clipboard. A clipboard command of the system goes first:
 * pbcopy, clip, wl-copy, xclip or xsel. Without one, or over SSH where it would fill the remote machine's clipboard, the
 * text goes to the terminal as an OSC 52 sequence, which most terminals copy to the local clipboard. The commands run
 * without a shell, and the text reaches them on their input, never as an argument.
 */
final class Clipboard {

    private Clipboard() {}

    /** The commands to try, in order, on the system {@code osName} names with the environment {@code env}. */
    static List<List<String>> commands(String osName, Map<String, String> env) {
        if (env.containsKey("SSH_CONNECTION") || env.containsKey("SSH_TTY")) {
            return List.of();
        }
        String os = osName.toLowerCase(Locale.ROOT);
        if (os.contains("mac")) {
            return List.of(List.of("pbcopy"));
        }
        if (os.contains("win")) {
            return List.of(List.of(Executables.system("clip")));
        }
        List<List<String>> commands = new ArrayList<>();
        if (env.containsKey("WSL_DISTRO_NAME") || env.containsKey("WSL_INTEROP")) {
            commands.add(List.of("clip.exe"));
        }
        if (env.containsKey("WAYLAND_DISPLAY")) {
            commands.add(List.of("wl-copy"));
        }
        if (env.containsKey("DISPLAY")) {
            commands.add(List.of("xclip", "-selection", "clipboard"));
            commands.add(List.of("xsel", "--clipboard", "--input"));
        }
        return List.copyOf(commands);
    }

    /**
     * The OSC 52 sequence that asks the terminal to copy {@code text}. Inside tmux it is sent twice: bare, for tmux's
     * {@code set-clipboard on}, and wrapped for {@code allow-passthrough}. Either setting is enough, and copying the
     * same text twice is harmless.
     */
    static String osc52(String text, Map<String, String> env) {
        String sequence =
                "\u001b]52;c;" + Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)) + "\u0007";
        if (env.containsKey("TMUX")) {
            return sequence + "\u001bPtmux;" + sequence.replace("\u001b", "\u001b\u001b") + "\u001b\\";
        }
        return sequence;
    }
}
