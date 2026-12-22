package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.repo.Readmes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The README the overview shows beside the files: the clone's, read from its disk, or the one GitHub names for a
 * branch of a repository that is not cloned.
 *
 * @param read whether the answer came: the README, none, or a failure
 * @param readme the README's path and text
 * @param failure why it could not be read
 * @param scroll the first row the tile shows, moved by the wheel over it or by the keys while it has the focus
 * @param focused whether R moved the keys to the tile from the files: the arrows then scroll it
 * @param links where its relative links lead on GitHub, and what its GitHub Actions badges say once read
 */
public record ReadmeTile(
        boolean read,
        Optional<ContentClient.Readme> readme,
        Optional<String> failure,
        int scroll,
        boolean focused,
        CommentText.Links links) {

    public static final ReadmeTile UNREAD =
            new ReadmeTile(false, Optional.empty(), Optional.empty(), 0, false, CommentText.Links.NONE);

    /**
     * A new text of the same file keeps the scroll, so a refresh does not send the reader back to the top, and what its
     * badges said until they are read again.
     *
     * @param base the links of the repository's files on the commit or branch shown, as if for a file at the root
     */
    ReadmeTile withReadme(Optional<ContentClient.Readme> value, CommentText.Links base) {
        boolean same = value.map(ContentClient.Readme::path).equals(readme.map(ContentClient.Readme::path));
        CommentText.Links next = new CommentText.Links(
                base.root(),
                value.map(ContentClient.Readme::path).orElse(""),
                same ? links.badges() : Map.of(),
                base.repo());
        // The focus goes back to the files when there is nothing left to scroll
        return new ReadmeTile(true, value, Optional.empty(), same ? scroll : 0, focused && value.isPresent(), next);
    }

    ReadmeTile withFailure(String message) {
        return new ReadmeTile(true, Optional.empty(), Optional.of(message), 0, false, CommentText.Links.NONE);
    }

    ReadmeTile scrolled(int delta, int last) {
        return new ReadmeTile(
                read, readme, failure, Math.min(Math.max(scroll + delta, 0), Math.max(0, last)), focused, links);
    }

    ReadmeTile withFocus(boolean value) {
        return new ReadmeTile(read, readme, failure, scroll, value, links);
    }

    /** What the GitHub Actions badges of the README say, by their images' addresses. */
    ReadmeTile withBadges(Map<String, String> value) {
        return new ReadmeTile(read, readme, failure, scroll, focused, links.withBadges(value));
    }

    /** Whether the README is laid out from Markdown rather than shown as plain text. */
    public boolean markdown() {
        return readme.filter(found -> Readmes.markdown(found.path())).isPresent();
    }

    /** The README's rows at {@code width} columns: laid out from Markdown, or its lines as they are. */
    public List<CommentText.Row> rows(int width) {
        if (readme.isEmpty()) {
            return List.of();
        }
        String text = readme.get().text();
        if (markdown()) {
            return CommentText.layout(text, width, links);
        }
        List<CommentText.Row> rows = new ArrayList<>();
        text.lines().forEach(line -> rows.add(new CommentText.Row(line.replace("\t", "    "), CommentText.Kind.TEXT)));
        return rows;
    }
}
