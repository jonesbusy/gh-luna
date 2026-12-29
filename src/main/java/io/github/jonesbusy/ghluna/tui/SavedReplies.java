package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.SavedReply;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The user's saved replies, listed under an editor's text by Ctrl+R. They are read from GitHub once per editor, the
 * first time the list opens, and never stored. While the list is open it takes the keys: what is typed filters it.
 *
 * @param open whether the list is on screen
 * @param requestId the request that reads them, or 0 before the first
 * @param read the replies, once read
 * @param failure why they could not be read; opening the list again asks again
 */
public record SavedReplies(
        boolean open,
        long requestId,
        Optional<List<SavedReply>> read,
        Optional<String> failure,
        String filter,
        int cursor) {

    /** Closed, nothing read yet. */
    static final SavedReplies NONE = new SavedReplies(false, 0, Optional.empty(), Optional.empty(), "", 0);

    public SavedReplies {
        read = read.map(List::copyOf);
    }

    /** The replies whose title or text holds every word of the filter, in GitHub's order. */
    public List<SavedReply> shown() {
        List<String> words =
                Arrays.asList(filter.strip().toLowerCase(Locale.ROOT).split("\\s+"));
        return read.orElse(List.of()).stream()
                .filter(reply -> {
                    String text = (reply.title() + " " + reply.body()).toLowerCase(Locale.ROOT);
                    return words.stream().allMatch(text::contains);
                })
                .toList();
    }

    /** The reply Enter inserts. */
    Optional<SavedReply> chosen() {
        List<SavedReply> shown = shown();
        return shown.isEmpty() ? Optional.empty() : Optional.of(shown.get(cursor));
    }

    /** Whether opening the list must ask GitHub: nothing asked yet, or the last read failed. */
    boolean unread() {
        return requestId == 0 || failure.isPresent();
    }

    SavedReplies opened() {
        return new SavedReplies(true, requestId, read, failure, "", 0);
    }

    SavedReplies closed() {
        return new SavedReplies(false, requestId, read, failure, "", 0);
    }

    SavedReplies asking(long id) {
        return new SavedReplies(open, id, read, Optional.empty(), filter, cursor);
    }

    SavedReplies withRead(List<SavedReply> value) {
        return new SavedReplies(open, requestId, Optional.of(value), Optional.empty(), filter, 0);
    }

    SavedReplies withFailure(String message) {
        return new SavedReplies(open, requestId, read, Optional.of(message), filter, cursor);
    }

    SavedReplies withFilter(String value) {
        return new SavedReplies(open, requestId, read, failure, value, 0);
    }

    SavedReplies moved(int delta) {
        int size = shown().size();
        return new SavedReplies(
                open, requestId, read, failure, filter, size == 0 ? 0 : Math.floorMod(cursor + delta, size));
    }
}
