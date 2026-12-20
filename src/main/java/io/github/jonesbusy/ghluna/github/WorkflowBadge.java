package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A GitHub Actions status badge in a README: the workflow it shows, by its file
 * ({@code https://github.com/o/r/actions/workflows/build.yml/badge.svg}) or, in the older form, by its name
 * ({@code https://github.com/o/r/workflows/Tests/badge.svg}), and the branch or event it is limited to.
 *
 * @param workflow the workflow's file name, or its name when {@code byName}
 */
public record WorkflowBadge(
        RepoRef repo, String workflow, boolean byName, Optional<String> branch, Optional<String> event) {

    private static final Pattern BADGE = Pattern.compile(
            "^https://github\\.com/([^/]+)/([^/]+)/(actions/workflows|workflows)/([^/?#]+)/badge\\.svg(?:\\?([^#]*))?(?:#.*)?$");

    /** The badge an image's address shows, or empty when it is no GitHub Actions badge. */
    public static Optional<WorkflowBadge> parse(String image) {
        Matcher matcher = BADGE.matcher(image);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        Optional<RepoRef> repo = RepoRef.parse(matcher.group(1) + "/" + matcher.group(2));
        if (repo.isEmpty()) {
            return Optional.empty();
        }
        String query = matcher.group(5) == null ? "" : matcher.group(5);
        return Optional.of(new WorkflowBadge(
                repo.get(),
                decoded(matcher.group(4)),
                matcher.group(3).equals("workflows"),
                parameter(query, "branch"),
                parameter(query, "event")));
    }

    private static Optional<String> parameter(String query, String name) {
        for (String pair : query.split("&")) {
            int equals = pair.indexOf('=');
            if (equals > 0 && pair.substring(0, equals).equals(name) && equals < pair.length() - 1) {
                return Optional.of(decoded(pair.substring(equals + 1)));
            }
        }
        return Optional.empty();
    }

    private static String decoded(String text) {
        try {
            return URLDecoder.decode(text, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException malformed) {
            return text;
        }
    }
}
