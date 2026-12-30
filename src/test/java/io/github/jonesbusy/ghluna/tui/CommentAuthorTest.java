package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.PullFixtures.clean;
import static io.github.jonesbusy.ghluna.tui.PullFixtures.comment;
import static io.github.jonesbusy.ghluna.tui.PullFixtures.withComments;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The key @ on a pull request or an issue: the profile of who wrote the entry under the cursor, or in the reader. */
class CommentAuthorTest {

    private static AppModel commentedBy(String author) {
        AppModel model = PullFixtures.openPull(
                withComments(clean(), List.of(comment(author, "Looks good", "2026-12-01T10:00:00Z")), List.of()));
        model.update(Command.END);
        return model;
    }

    private static String profile(Effect effect) {
        return assertInstanceOf(Effect.LoadProfile.class, effect).login();
    }

    private static boolean offered(AppModel model) {
        return AppView.hintsFor(model.state()).contains(KeyMap.AUTHOR_HINT);
    }

    @Test
    void theAuthorOfTheCommentUnderTheCursorOpensAndEscComesBackToIt() {
        AppModel model = commentedBy("hubot");
        assertTrue(offered(model));
        var before = model.state().open();
        assertEquals("hubot", profile(model.update(Command.AUTHOR)));
        assertNotNull(model.state().profile());
        model.update(Command.CLOSE_OVERLAY);
        assertNull(model.state().profile());
        assertEquals(before, model.state().open());
    }

    @Test
    void theDescriptionHasItsAuthorToo() {
        AppModel model = commentedBy("hubot");
        model.update(Command.HOME);
        String author = model.state()
                .open()
                .work()
                .detail()
                .orElseThrow()
                .conversation()
                .getFirst()
                .author();
        assertEquals(author, profile(model.update(Command.AUTHOR)));
    }

    @Test
    void theReaderStaysOpenUnderTheProfile() {
        AppModel model = commentedBy("hubot");
        model.update(Command.OPEN);
        var reader = model.state().reader();
        assertTrue(reader.isPresent());
        assertTrue(offered(model));
        assertEquals("hubot", profile(model.update(Command.AUTHOR)));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(reader, model.state().reader());
    }

    @ParameterizedTest
    @ValueSource(strings = {"renovate[bot]", "ghost"})
    void aBotOrADeletedAccountHasNoProfile(String author) {
        AppModel model = commentedBy(author);
        assertFalse(offered(model));
        assertEquals(Effect.NONE, model.update(Command.AUTHOR));
        assertNull(model.state().profile());
        assertEquals(
                author + " has no profile",
                model.state()
                        .open()
                        .work()
                        .detail()
                        .orElseThrow()
                        .note()
                        .orElseThrow()
                        .text());
    }

    @Test
    void anIssueOpensTheAuthorOfItsComments() {
        AppModel model = IssueFixtures.opened(
                IssueFixtures.open(), List.of(comment("hubot", "Same here", "2026-12-11T10:00:00Z")));
        assertEquals("bob", profile(model.update(Command.AUTHOR)));
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.END);
        assertEquals("hubot", profile(model.update(Command.AUTHOR)));
    }

    @Test
    void aProposalWaitingForEnterKeepsTheKeys() {
        AppModel model = commentedBy("hubot");
        model.update(Command.CLOSE);
        assertTrue(model.state().open().work().detail().orElseThrow().proposed().isPresent());
        assertEquals(Effect.NONE, model.update(Command.AUTHOR));
        assertNull(model.state().profile());
    }
}
