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
 *
 * <p>Ctrl+V reads it back with the matching command: pbpaste, PowerShell's Get-Clipboard, wl-paste, xclip or xsel.
 * Over SSH there is nothing to read: the remote machine's clipboard is not the user's, and terminals refuse to answer an
 * OSC 52 read, so the terminal's own paste key is the way.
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
     * The commands that print the clipboard, to try in order, on the system {@code osName} names with the environment
     * {@code env}; with {@code selection}, those that print the primary selection, which only X11 and Wayland have.
     */
    static List<List<String>> readCommands(String osName, Map<String, String> env, boolean selection) {
        if (env.containsKey("SSH_CONNECTION") || env.containsKey("SSH_TTY")) {
            return List.of();
        }
        String os = osName.toLowerCase(Locale.ROOT);
        if (os.contains("mac")) {
            return selection ? List.of() : List.of(List.of("pbpaste"));
        }
        List<String> powershell = List.of("-NoProfile", "-Command", "Get-Clipboard");
        if (os.contains("win")) {
            return selection
                    ? List.of()
                    : List.of(concat(
                            Executables.system("WindowsPowerShell\\v1.0\\powershell", env.get("SystemRoot")),
                            powershell));
        }
        List<List<String>> commands = new ArrayList<>();
        if (!selection && (env.containsKey("WSL_DISTRO_NAME") || env.containsKey("WSL_INTEROP"))) {
            commands.add(concat("powershell.exe", powershell));
        }
        if (env.containsKey("WAYLAND_DISPLAY")) {
            commands.add(
                    selection ? List.of("wl-paste", "--primary", "--no-newline") : List.of("wl-paste", "--no-newline"));
        }
        if (env.containsKey("DISPLAY")) {
            commands.add(List.of("xclip", "-o", "-selection", selection ? "primary" : "clipboard"));
            commands.add(List.of("xsel", selection ? "--primary" : "--clipboard", "--output"));
        }
        return List.copyOf(commands);
    }

    private static List<String> concat(String program, List<String> arguments) {
        List<String> command = new ArrayList<>();
        command.add(program);
        command.addAll(arguments);
        return List.copyOf(command);
    }

    /**
     * The text a clipboard command printed, as a paste gives it: Windows' line ends become {@code \n}, and the line end
     * Get-Clipboard adds after the last line goes.
     */
    static String pasted(String output, boolean powershell) {
        String text = output.replace("\r\n", "\n");
        return powershell && text.endsWith("\n") ? text.substring(0, text.length() - 1) : text;
    }

    /** Some terminals cut an OSC 52 sequence longer than this, or drop it. */
    private static final int LARGE_BYTES = 100_000;

    /** The note of a text sent as OSC 52; {@code what} names it. Short enough for a popup 80 columns wide. */
    static String sent(String what, String text) {
        return text.getBytes(StandardCharsets.UTF_8).length > LARGE_BYTES
                ? "Sent " + what + ": the terminal may cut it"
                : "Sent " + what + " to the terminal's clipboard";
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
