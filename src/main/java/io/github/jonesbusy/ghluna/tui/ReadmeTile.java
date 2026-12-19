package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.repo.Readmes;
import java.util.ArrayList;
import java.util.List;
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
 */
public record ReadmeTile(
        boolean read, Optional<ContentClient.Readme> readme, Optional<String> failure, int scroll, boolean focused) {

    public static final ReadmeTile UNREAD = new ReadmeTile(false, Optional.empty(), Optional.empty(), 0, false);

    /** A new text of the same file keeps the scroll, so a refresh does not send the reader back to the top. */
    ReadmeTile withReadme(Optional<ContentClient.Readme> value) {
        boolean same = value.map(ContentClient.Readme::path).equals(readme.map(ContentClient.Readme::path));
        // The focus goes back to the files when there is nothing left to scroll
        return new ReadmeTile(true, value, Optional.empty(), same ? scroll : 0, focused && value.isPresent());
    }

    ReadmeTile withFailure(String message) {
        return new ReadmeTile(true, Optional.empty(), Optional.of(message), 0, false);
    }

    ReadmeTile scrolled(int delta, int last) {
        return new ReadmeTile(read, readme, failure, Math.min(Math.max(scroll + delta, 0), Math.max(0, last)), focused);
    }

    ReadmeTile withFocus(boolean value) {
        return new ReadmeTile(read, readme, failure, scroll, value);
    }

    /** Whether {@code path} is the README shown: Enter lays it out when it is Markdown. */
    public boolean isReadme(String path) {
        return readme.filter(found -> found.path().equals(path)).isPresent();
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
            return CommentText.layout(text, width);
        }
        List<CommentText.Row> rows = new ArrayList<>();
        text.lines().forEach(line -> rows.add(new CommentText.Row(line.replace("\t", "    "), CommentText.Kind.TEXT)));
        return rows;
    }
}
