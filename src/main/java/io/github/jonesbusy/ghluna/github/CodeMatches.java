package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.List;
import java.util.OptionalInt;

/**
 * One page of the files GitHub's code search finds.
 *
 * @param total how many files GitHub found in all
 * @param more whether GitHub can list files after these
 * @param incomplete whether GitHub gave up before it had searched everything
 */
public record CodeMatches(List<File> files, int total, boolean more, boolean incomplete) {

    public CodeMatches {
        files = List.copyOf(files);
    }

    /**
     * A file found.
     *
     * @param commit the commit GitHub searched, so the file opened is the one the matches come from
     * @param url the file's page on GitHub, at that commit
     * @param hits the lines that match, empty when only the path does
     */
    public record File(RepoRef repo, String path, String commit, String url, List<Hit> hits) {

        public File {
            hits = List.copyOf(hits);
        }

        /** Whether both are the same file, at whatever commit. */
        public boolean sameAs(File other) {
            return repo.equals(other.repo) && path.equals(other.path);
        }
    }

    /** The characters {@code from} to {@code to}, exclusive, of a line. */
    public record Range(int from, int to) {}

    /**
     * A line that matches. GitHub gives no line number: only an excerpt, cut from the file as it is.
     *
     * @param excerpt the lines around the match, with Unix line ends
     * @param row the line's place in the excerpt, from 0
     * @param ranges what matches in the line, in order
     */
    public record Hit(String excerpt, int row, List<Range> ranges) {

        public Hit {
            ranges = List.copyOf(ranges);
        }

        /** The excerpt's lines. */
        public List<String> lines() {
            return List.of(excerpt.split("\n", -1));
        }

        public String line() {
            return lines().get(row);
        }

        /** The line's place, from 0, in the whole {@code text} of the file, or empty when the text does not hold it. */
        public OptionalInt lineIn(String text) {
            int at = text.indexOf(excerpt);
            if (at < 0) {
                return OptionalInt.empty();
            }
            return OptionalInt.of(
                    (int) text.substring(0, at).chars().filter(c -> c == '\n').count() + row);
        }
    }
}
