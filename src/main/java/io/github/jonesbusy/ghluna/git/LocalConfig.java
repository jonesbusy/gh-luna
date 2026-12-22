package io.github.jonesbusy.ghluna.git;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The settings of a repository's own git configuration that make git run a program, read another file or work on
 * another folder. A plain clone sets none of them: {@code git clone} never copies a configuration.
 */
final class LocalConfig {

    /** Exact names, lowercased as {@code git config --name-only} writes the section and the key. */
    private static final Set<String> NAMES = Set.of(
            "core.fsmonitor",
            "core.sshcommand",
            "core.worktree",
            "core.hookspath",
            "core.gitproxy",
            "core.askpass",
            "core.alternaterefscommand",
            "diff.external");

    /** Whole sections: every key in them names a program or another file. */
    private static final Set<String> SECTIONS =
            Set.of("credential", "filter", "gpg", "include", "includeif", "protocol");

    /** Keys of {@code remote.<name>.*}, {@code diff.<driver>.*} and {@code merge.<driver>.*} that name a program. */
    private static final Set<String> SUBSECTION_KEYS = Set.of(
            "remote.uploadpack", "remote.receivepack", "remote.vcs", "diff.command", "diff.textconv", "merge.driver");

    private LocalConfig() {}

    /** The names listed by {@code git config -z --name-only --list}: one per NUL, or per line without {@code -z}. */
    static List<String> names(String output) {
        List<String> names = new ArrayList<>();
        for (String name : output.split("[\0\n]")) {
            if (!name.isBlank()) {
                names.add(name.strip());
            }
        }
        return names;
    }

    /** The risky names among {@code names}, each once, in their order. */
    static List<String> risky(List<String> names) {
        Set<String> found = new LinkedHashSet<>();
        for (String name : names) {
            if (risky(name)) {
                found.add(name);
            }
        }
        return List.copyOf(found);
    }

    static boolean risky(String name) {
        int first = name.indexOf('.');
        int last = name.lastIndexOf('.');
        if (first <= 0 || last == name.length() - 1) {
            return false;
        }
        // git compares sections and keys case-insensitively; a subsection keeps its case and may hold dots
        String section = name.substring(0, first).toLowerCase(Locale.ROOT);
        String key = name.substring(last + 1).toLowerCase(Locale.ROOT);
        if (SECTIONS.contains(section)) {
            return true;
        }
        if (first == last) {
            return NAMES.contains(section + "." + key);
        }
        return SUBSECTION_KEYS.contains(section + "." + key);
    }

    /** Whether the work tree setting is among {@code names}: it is legitimate when it names the folder itself. */
    static boolean movesWorkTree(List<String> names) {
        return names.stream().anyMatch(name -> name.equalsIgnoreCase("core.worktree"));
    }

    /** Whether git also reads a per-worktree file, {@code config.worktree}, which {@code --local} leaves out. */
    static boolean perWorktree(List<String> names) {
        return names.stream().anyMatch(name -> name.equalsIgnoreCase("extensions.worktreeconfig"));
    }
}
