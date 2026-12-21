package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Comment;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** A conversation longer than the texts {@link CommentText} keeps laid out, drawn again and again. */
class LongConversationTest {

    /** The width of a comment's text in the conversation of an 80-column terminal. */
    private static final int TEXT_WIDTH = 72;

    @Test
    void eachFrameLaysOutOnlyTheEntriesThatCanShow() {
        List<Comment> comments = IntStream.range(0, 300)
                .mapToObj(index -> PullFixtures.comment(
                        "user" + index, "comment number " + index + " " + "word ".repeat(30), "2026-12-11T09:00:00Z"))
                .toList();
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(PullFixtures.clean(), comments, List.of()));
        model.update(Action.Command.MOVE_DOWN);
        String body = comments.getFirst().body();
        AppView view = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

        String frame = Frames.toPlainText(Frames.render(view.render(model.state(), 80, 24), 80, 24));
        List<CommentText.Row> laid = CommentText.layout(body, TEXT_WIDTH);
        assertTrue(frame.contains(laid.getFirst().text().strip()), frame);
        view.render(model.state(), 80, 24);

        assertSame(
                laid,
                CommentText.layout(body, TEXT_WIDTH),
                "the comment under the cursor stays laid out: the 299 others were not laid out again");
    }
}
