package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.text.CharWidth;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CaretTest {

    private static final String QUERY = "is:issue is:open author:renovate[bot] org:jonesbusy";

    private static AppModel model() {
        return new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
    }

    private static AppModel searching(String query) {
        AppModel model = model();
        model.update(Command.NEXT_TAB);
        assertEquals(Screen.SEARCH, model.state().screen());
        model.update(Command.START_FILTER);
        type(model, query);
        return model;
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static void press(AppModel model, Command command, int times) {
        for (int index = 0; index < times; index++) {
            model.update(command);
        }
    }

    private static String typed(AppModel model) {
        return model.state().search().typed().keyword();
    }

    @Test
    void aWordInTheMiddleOfAQueryIsReplacedAndTheWholeQueryIsSent() {
        AppModel model = searching(QUERY);
        press(model, Command.FOLD, " author:renovate[bot] org:jonesbusy".length());
        press(model, Command.BACKSPACE, "open".length());
        type(model, "closed");
        String edited = QUERY.replace("open", "closed");
        assertEquals(edited, typed(model));
        assertEquals(
                edited,
                assertInstanceOf(Effect.GlobalQuery.class, model.update(Command.OPEN))
                        .terms());
    }

    @Test
    void aCodeSearchIsEditedInTheMiddleToo() {
        AppModel model = model();
        model.update(Command.NEXT_TAB);
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.START_FILTER);
        type(model, "Http repo:o/n");
        press(model, Command.FOLD, " repo:o/n".length());
        type(model, "Client");
        assertEquals("HttpClient repo:o/n", typed(model));
    }

    @Test
    void theCaretStopsAtBothEndsAndNeverSplitsAnEmoji() {
        AppModel model = searching("a🚀b");
        press(model, Command.FOLD, 9);
        press(model, Command.BACKSPACE, 2);
        assertEquals("a🚀b", typed(model));
        press(model, Command.UNFOLD, 2);
        model.update(Command.BACKSPACE);
        assertEquals("ab", typed(model));
        press(model, Command.UNFOLD, 9);
        type(model, "c");
        assertEquals("abc", typed(model));
    }

    @Test
    void deleteErasesAfterTheCaretAndPasteGoesIn() {
        AppModel model = searching("one three");
        press(model, Command.FOLD, "three".length());
        model.update(new Action.Paste("two\n"));
        type(model, " ");
        assertEquals("one two three", typed(model));
        press(model, Command.DELETE, 2);
        assertEquals("one two ree", typed(model));
        press(model, Command.UNFOLD, 3);
        model.update(Command.DELETE);
        assertEquals("one two ree", typed(model));
    }

    @Test
    void tabCompletesTheWordAtTheCaretAndKeepsTheOnesAfter() {
        AppModel model = searching("is:cl author:me");
        press(model, Command.FOLD, " author:me".length() + 1);
        model.update(Command.COMPLETE);
        assertEquals("is:closed author:me", typed(model));
        type(model, "x ");
        assertEquals("is:closed x author:me", typed(model));
    }

    @Test
    void theSuggestionsFollowTheWordAtTheCaret() {
        AppModel model = searching("is:cl author:me");
        assertFalse(ScreensGoldenTest.frame(model, 80, 24).contains("is:closed"));
        press(model, Command.FOLD, " author:me".length());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("is:cl▏ author:me  is:closed"));
    }

    @Test
    void aFilterTypedOnStartsAtItsEnd() {
        AppModel model = searching("is:pr");
        press(model, Command.FOLD, 3);
        model.update(Command.OPEN);
        model.update(Command.START_FILTER);
        type(model, " x");
        assertEquals("is:pr x", typed(model));
    }

    @Test
    void aMoveInTheResultsKeepsAnEditNotSentAndEscDropsIt() {
        AppModel model = model();
        model.update(Command.NEXT_TAB);
        model.onGlobalSearch(
                GlobalSearchTest.submit(model, "is:issue").requestId(),
                new Items.Ready(List.of(IssueFixtures.item(), PullFixtures.item(42))));
        model.update(Command.START_FILTER);
        type(model, " is:open");
        model.update(Command.MOVE_DOWN);
        assertFalse(model.state().filtering());
        assertEquals("is:issue is:open", typed(model));
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("/ is:issue is:open  not searched yet"));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals("is:issue", typed(model));
        assertEquals(2, model.state().search().rows().size());
    }

    @Test
    void theArrowsFoldTheRepositoryListOnlyWhileNothingIsTyped() {
        AppModel model = model();
        model.update(Command.SHOW_PICKER);
        model.update(Command.START_FILTER);
        type(model, "lna");
        press(model, Command.FOLD, 2);
        type(model, "u");
        assertEquals("luna", model.state().picker().filter());
        assertTrue(model.state().picker().folded().isEmpty());
    }

    @Test
    void theHelpAndTheOwnerOfAScopeHaveTheCaret() {
        AppModel model = model();
        model.update(Command.TOGGLE_HELP);
        model.update(Command.START_FILTER);
        type(model, "mrge");
        press(model, Command.FOLD, 3);
        type(model, "e");
        assertEquals("merge", model.state().help().keyword());
        press(model, Command.CLOSE_OVERLAY, 2);

        model.update(Command.SHOW_PICKER);
        model.update(Command.CHANGE_SCOPE);
        type(model, "ocat");
        press(model, Command.FOLD, 3);
        type(model, "ct");
        assertEquals("octcat", model.state().picker().context().slug());
        model.update(Command.DELETE);
        assertEquals("octat", model.state().picker().context().slug());
    }

    @Test
    void theCaretIsInViewWhereverItIsInALongText() {
        for (int at = 0; at <= QUERY.length(); at++) {
            String shown = new Caret(QUERY, at).shown(QUERY, 20).toString();
            assertTrue(shown.contains(Caret.MARK), shown);
            assertTrue(CharWidth.of(shown) <= 21, shown);
        }
        assertEquals("is:▏open", new Caret("is:open", 3).shown("is:open", 20).toString());
        assertEquals("other▏", new Caret("is:open", 3).shown("other", 20).toString());
    }
}
