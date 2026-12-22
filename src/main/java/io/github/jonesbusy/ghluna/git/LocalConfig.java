package io.github.jonesbusy.ghluna.git;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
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

    /** One setting as {@code git config --list -z} writes it: a key given without {@code =} has no value. */
    record Entry(String name, Optional<String> value) {}

    /**
     * The settings listed by {@code git config -z --list}: each ends with a NUL, and a line break parts the name from
     * the value.
     */
    static List<Entry> entries(String output) {
        List<Entry> entries = new ArrayList<>();
        for (String record : Git.splitRecords(output)) {
            int newline = record.indexOf('\n');
            String name = newline < 0 ? record : record.substring(0, newline);
            if (!name.isBlank()) {
                entries.add(new Entry(
                        name.strip(), newline < 0 ? Optional.empty() : Optional.of(record.substring(newline + 1))));
            }
        }
        return entries;
    }

    /**
     * A digest of the risky settings, values included, and of the hooks with a digest of each one's content: what the
     * user saw when trusting the folder. Order does not count. Only the digest is kept, never a value, which may hold a
     * secret.
     */
    static String fingerprint(List<Entry> settings, Map<String, String> hooks) {
        List<List<String>> items = new ArrayList<>();
        for (Entry entry : settings) {
            items.add(List.of(
                    "config",
                    entry.name(),
                    entry.value().isPresent() ? "=" : "",
                    entry.value().orElse("")));
        }
        hooks.forEach((name, digest) -> items.add(List.of("hook", name, digest)));
        // Each field carries its length, so no two different sets of settings write the same bytes
        List<String> encoded = items.stream()
                .map(fields -> fields.stream()
                        .map(field -> field.length() + ":" + field)
                        .reduce("", String::concat))
                .sorted()
                .toList();
        MessageDigest digest = sha256();
        for (String item : encoded) {
            digest.update((item.length() + ";" + item).getBytes(StandardCharsets.UTF_8));
        }
        return "sha256:" + HexFormat.of().formatHex(digest.digest());
    }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", missing);
        }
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
