package io.github.jonesbusy.ghluna.git;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * A remote of the clone, read from its git configuration.
 *
 * @param name the remote's name
 * @param url where it fetches from
 * @param pushUrl where it pushes to, when that is another address and the remote is not blocked
 * @param blocked whether gh-luna blocked pushes to it
 */
public record GitRemote(String name, String url, Optional<String> pushUrl, boolean blocked) {

    /**
     * The push address of a blocked remote: git knows no such transport, so a push from a terminal fails too, while a
     * fetch, which reads {@code url}, still works.
     */
    public static final String BLOCKED_URL = "no_push://blocked-by-gh-luna";

    /** Where a blocked remote keeps the push address it had, to put it back on unblock. */
    static final String SAVED_PUSH_URL = "gh-luna-pushurl";

    /** Whether {@code name} is a remote name git takes as a remote and never as an option or a path. */
    public static boolean validName(String name) {
        return name != null
                && !name.isEmpty()
                && !name.startsWith("-")
                && !name.startsWith(".")
                && !name.endsWith(".")
                && !name.contains("..")
                && name.chars().allMatch(c -> Character.isLetterOrDigit(c) || c == '-' || c == '_' || c == '.');
    }

    /** Whether {@code url} is an address a remote may take: no option, no space, no line break. */
    public static boolean validUrl(String url) {
        return url != null
                && !url.isBlank()
                && !url.startsWith("-")
                && url.chars().noneMatch(Character::isWhitespace)
                && !url.startsWith("ext::")
                && !url.startsWith("fd::");
    }

    /**
     * Reads the lines of {@code git config --get-regexp ^remote\.}: a key, a space, then its value. A remote without a
     * fetch address is left out. In the order git lists them.
     */
    static List<GitRemote> parse(List<String> lines) {
        Map<String, Map<String, String>> remotes = new LinkedHashMap<>();
        for (String line : lines) {
            int space = line.indexOf(' ');
            String key = space < 0 ? line.strip() : line.substring(0, space);
            String value = space < 0 ? "" : line.substring(space + 1).strip();
            int last = key.lastIndexOf('.');
            if (!key.startsWith("remote.") || last <= "remote.".length()) {
                continue;
            }
            String name = key.substring("remote.".length(), last);
            String variable = key.substring(last + 1).toLowerCase(Locale.ROOT);
            // The first value wins: a remote with more than one push address keeps its first in the popup
            remotes.computeIfAbsent(name, ignored -> new LinkedHashMap<>()).putIfAbsent(variable, value);
        }
        List<GitRemote> found = new ArrayList<>();
        remotes.forEach((name, values) -> {
            String url = values.get("url");
            if (url == null || url.isEmpty()) {
                return;
            }
            Optional<String> push = Optional.ofNullable(values.get("pushurl")).filter(value -> !value.isEmpty());
            boolean blocked = push.filter(BLOCKED_URL::equals).isPresent();
            found.add(new GitRemote(
                    name, url, blocked ? Optional.empty() : push.filter(value -> !value.equals(url)), blocked));
        });
        return found;
    }
}
