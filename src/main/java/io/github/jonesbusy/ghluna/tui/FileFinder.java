package io.github.jonesbusy.ghluna.tui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Finds files by a typed name, as an editor's "go to file" does: the letters typed must appear in the path in order,
 * ignoring case. A match in the file's own name ranks above one spread over its folders, a run of letters above
 * scattered ones, and a short path above a long one.
 */
public final class FileFinder {

    /** How many matches are kept: more would not help anyone choose, and a huge tree stays quick. */
    static final int LIMIT = 500;

    /**
     * A path that matches, and where.
     *
     * @param positions the indexes in {@code path} of the letters that matched, ascending
     */
    public record Match(String path, List<Integer> positions, int score) {

        public Match {
            positions = List.copyOf(positions);
        }
    }

    /** The best matches, and how many paths matched in all. */
    public record Found(List<Match> matches, int total) {

        public Found {
            matches = List.copyOf(matches);
        }
    }

    private FileFinder() {}

    /** The paths that match {@code typed}, best first, at most {@link #LIMIT}. Nothing typed keeps the tree's order. */
    public static Found find(List<String> paths, String typed) {
        String query = typed.strip().replace(" ", "").toLowerCase(Locale.ROOT);
        if (query.isEmpty()) {
            List<Match> all = paths.stream()
                    .limit(LIMIT)
                    .map(path -> new Match(path, List.of(), 0))
                    .toList();
            return new Found(all, paths.size());
        }
        List<Match> found = new ArrayList<>();
        for (String path : paths) {
            match(path, query).ifPresent(found::add);
        }
        found.sort(Comparator.comparingInt(Match::score).reversed().thenComparing(Match::path));
        return new Found(found.size() > LIMIT ? found.subList(0, LIMIT) : found, found.size());
    }

    /** How {@code query}, lowercase, matches {@code path}, if it does. */
    static Optional<Match> match(String path, String query) {
        String lower = path.toLowerCase(Locale.ROOT);
        int nameStart = lower.lastIndexOf('/') + 1;
        // The whole query in the file's name: what someone typing a name almost always means
        int inName = lower.indexOf(query, nameStart);
        if (inName >= 0) {
            int score = 3000 + (inName == nameStart ? 500 : boundary(path, inName) ? 200 : 0) - path.length();
            if (lower.length() - nameStart == query.length()) {
                score += 500;
            }
            return Optional.of(new Match(path, run(inName, query.length()), score));
        }
        int inPath = lower.indexOf(query);
        if (inPath >= 0) {
            int score = 2000 + (boundary(path, inPath) ? 200 : 0) - path.length();
            return Optional.of(new Match(path, run(inPath, query.length()), score));
        }
        List<Integer> positions = new ArrayList<>(query.length());
        int at = 0;
        for (int index = 0; index < query.length(); index++) {
            int next = lower.indexOf(query.charAt(index), at);
            if (next < 0) {
                return Optional.empty();
            }
            positions.add(next);
            at = next + 1;
        }
        int score = 1000 - path.length();
        for (int index = 0; index < positions.size(); index++) {
            int position = positions.get(index);
            if (boundary(path, position)) {
                score += 30;
            }
            if (index > 0 && positions.get(index - 1) == position - 1) {
                score += 15;
            }
            if (position >= nameStart) {
                score += 10;
            }
        }
        return Optional.of(new Match(path, positions, score));
    }

    /** Whether a word starts at {@code index}: after a separator, or a capital after a lowercase letter. */
    private static boolean boundary(String path, int index) {
        if (index == 0) {
            return true;
        }
        char before = path.charAt(index - 1);
        char here = path.charAt(index);
        return before == '/'
                || before == '.'
                || before == '_'
                || before == '-'
                || Character.isUpperCase(here) && Character.isLowerCase(before);
    }

    private static List<Integer> run(int start, int length) {
        List<Integer> positions = new ArrayList<>(length);
        for (int index = 0; index < length; index++) {
            positions.add(start + index);
        }
        return positions;
    }
}
