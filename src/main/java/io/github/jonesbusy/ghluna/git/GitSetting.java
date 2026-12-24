package io.github.jonesbusy.ghluna.git;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A setting of git's configuration that applies to a clone. What may be a secret is masked when it is read, in the name
 * as in the value: the screen, the clipboard and the logs only ever get the mask.
 *
 * @param scope {@code system}, {@code global}, {@code local}, {@code worktree} or {@code command}
 * @param origin the file it is in, or what else gave it
 * @param value empty for a name given without {@code =}, which git reads as true
 * @param overridden whether a later file, or a later line, sets it again: git does not use this value
 */
public record GitSetting(String scope, String origin, String name, Optional<String> value, boolean overridden) {

    public static final String MASK = "***";

    /** Keys git reads every value of: a second one adds to the first instead of replacing it. */
    private static final Set<String> MULTIPLE = Set.of(
            "remote.fetch",
            "remote.push",
            "remote.url",
            "remote.pushurl",
            "url.insteadof",
            "url.pushinsteadof",
            "branch.merge",
            "credential.helper",
            "http.extraheader",
            "include.path",
            "includeif.path",
            "safe.directory",
            "safe.barerepository",
            "core.gitproxy",
            "push.pushoption",
            "transfer.hiderefs",
            "fetch.hiderefs",
            "receive.hiderefs",
            "uploadpack.hiderefs",
            "log.excludedecoration",
            "blame.ignorerevsfile",
            "notes.displayref",
            "notes.rewriteref",
            "versionsort.suffix",
            "maintenance.repo");

    /** Words in a key that say its value is a secret. */
    private static final Pattern SECRET_KEY = Pattern.compile("pass|pwd|token|secret|oauth|api-?key|extraheader");

    /** Up to the last {@code @}: a password typed as it is may hold a slash or a space. */
    private static final Pattern URL_USER = Pattern.compile("://[^\\n]*@");

    /** {@code user:password@host}, which a proxy may be given as; {@code git@host:path} has no password. */
    private static final Pattern BARE_USER = Pattern.compile("(?<![^\\s\"'=])[^\\s/@:]+:(?!//)[^\\s@]+@");

    private static final Pattern QUERY_SECRET =
            Pattern.compile("(?i)([?&][\\w-]*(?:token|key|secret|pass|auth|sig)[\\w-]*=)[^&\\s\"']+");
    private static final Pattern AUTHORIZATION = Pattern.compile("(?i)(authorization\\s*[:=]\\s*)[^\\n]+");
    private static final Pattern BEARER = Pattern.compile("(?i)\\b(bearer\\s+)\\S+");
    private static final Pattern TOKEN = Pattern.compile("\\b(?:gh[pousr]_|github_pat_|glpat-)[\\w-]+");

    /** The setting as {@code git config} takes it, masked. */
    public String line() {
        return name + value.map(text -> "=" + text).orElse("");
    }

    /**
     * Reads {@code git config --list --show-scope --show-origin -z}: a scope, an origin, then the name and its value on
     * the next line. The settings a user looks for first lead, those of {@code branch} included, then the others by
     * name.
     */
    static List<GitSetting> parse(List<String> records, String branch) {
        List<GitSetting> read = new ArrayList<>();
        for (int index = 0; index + 2 < records.size(); index += 3) {
            String scope = records.get(index);
            for (LocalConfig.Entry entry : LocalConfig.entries(records.get(index + 2) + "\0")) {
                // The one gh-luna itself passes to every git command: see Git.execute
                if (!(scope.equals("command") && entry.name().equals("submodule.recurse"))) {
                    read.add(new GitSetting(scope, origin(records.get(index + 1)), entry.name(), entry.value(), false));
                }
            }
        }
        List<GitSetting> settings = new ArrayList<>();
        Set<String> set = new HashSet<>();
        // The last one wins: from the end, a name met before is one that git does not use
        for (GitSetting setting : read.reversed()) {
            boolean again = !set.add(setting.name()) && !MULTIPLE.contains(plainName(setting.name()));
            settings.addFirst(new GitSetting(
                    setting.scope(),
                    masked(setting.origin()),
                    masked(setting.name()),
                    setting.value().map(value -> masked(setting.name(), value)),
                    again));
        }
        List<String> first = List.of(
                "user.name",
                "user.email",
                "user.signingkey",
                "commit.gpgsign",
                "tag.gpgsign",
                "gpg.format",
                "pull.rebase",
                "branch." + branch + ".remote",
                "branch." + branch + ".merge",
                "branch." + branch + ".rebase",
                "branch." + branch + ".pushremote");
        settings.sort(Comparator.comparingInt((GitSetting setting) -> {
                    int at = first.indexOf(setting.name());
                    return at < 0 ? first.size() : at;
                })
                .thenComparing(GitSetting::name)
                .thenComparing(GitSetting::overridden));
        return List.copyOf(settings);
    }

    private static String origin(String origin) {
        return origin.startsWith("file:") ? origin.substring("file:".length()) : origin;
    }

    /** The section and the key without what is between them: {@code remote.url} for {@code remote.origin.url}. */
    private static String plainName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        int first = lower.indexOf('.');
        return first < 0 ? lower : lower.substring(0, first) + lower.substring(lower.lastIndexOf('.'));
    }

    static String masked(String name, String value) {
        String plain = plainName(name);
        if (plain.startsWith("credential.")) {
            return MASK;
        }
        boolean flag = value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false");
        return !flag && SECRET_KEY.matcher(plain).find() ? MASK : masked(value);
    }

    /** {@code text}, such as the address of a remote, without the login, password or token it may hold. */
    public static String masked(String text) {
        String safe = URL_USER.matcher(text).replaceAll("://***@");
        safe = BARE_USER.matcher(safe).replaceAll("***@");
        safe = QUERY_SECRET.matcher(safe).replaceAll("$1***");
        safe = AUTHORIZATION.matcher(safe).replaceAll("$1***");
        safe = BEARER.matcher(safe).replaceAll("$1***");
        return TOKEN.matcher(safe).replaceAll(MASK);
    }
}
