package io.github.jonesbusy.ghluna.github;

import java.util.List;

/**
 * The names a review request takes: a user's login, or a team as {@code org/slug}. A login never holds a slash, so one
 * list carries both, as the reviewer picker shows them.
 */
public final class Reviewers {

    private Reviewers() {}

    /** A team of {@code org}, as the picker names it. */
    public static String team(String org, String slug) {
        return org + "/" + slug;
    }

    /** Whether the name is a team's. */
    public static boolean isTeam(String name) {
        return name.indexOf('/') >= 0;
    }

    /** The logins among {@code names}. */
    public static List<String> users(List<String> names) {
        return names.stream().filter(name -> !isTeam(name)).toList();
    }

    /** The teams' slugs among {@code names}, which GitHub takes as {@code team_reviewers}. */
    public static List<String> teamSlugs(List<String> names) {
        return names.stream()
                .filter(Reviewers::isTeam)
                .map(name -> name.substring(name.indexOf('/') + 1))
                .toList();
    }
}
