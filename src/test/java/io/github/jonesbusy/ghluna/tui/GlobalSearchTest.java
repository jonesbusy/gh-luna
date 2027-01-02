package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class GlobalSearchTest {
    private final AppModel model = new AppModel(
            new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);

    static Effect.GlobalQuery submit(AppModel model, String text) {
        model.update(Command.START_FILTER);
        text.codePoints().forEach(c -> assertEquals(Effect.NONE, model.update(new Action.Type(c))));
        return assertInstanceOf(Effect.GlobalQuery.class, model.update(Command.OPEN));
    }

    @Test
    void gOpensTheRepositoryAndEscReturnsToTheList() {
        model.update(Command.NEXT_TAB);
        model.onGlobalSearch(submit(model, "is:issue").requestId(), new Items.Ready(List.of(IssueFixtures.item())));
        model.update(Command.COPILOT);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(IssueFixtures.item().repo(), model.state().open().repo());
        assertEquals(Section.OVERVIEW, model.state().open().work().section());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.SEARCH, model.state().screen());
    }

    @Test
    void searchesAndReturnsToTheSelectedResult() {
        model.update(Command.NEXT_TAB);
        assertEquals(Screen.SEARCH, model.state().screen());
        String terms = "author:@me label:\"good first issue\"";
        Effect.GlobalQuery query = submit(model, terms);
        assertEquals(terms, query.terms());
        model.onGlobalSearch(query.requestId(), new Items.Ready(List.of(IssueFixtures.item(), PullFixtures.item(42))));
        model.update(Command.OPEN);
        assertTrue(model.state().open().work().issue().isPresent());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.SEARCH, model.state().screen());
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertTrue(model.state().open().work().pull().isPresent());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(1, model.state().search().cursor());
        assertEquals(terms, model.state().search().query());
    }

    @Test
    void showsTheResetTimeAndKeepsTheQueryWhenAnEditIsCancelled() {
        model.update(Command.NEXT_TAB);
        Effect.GlobalQuery query = submit(model, "is:issue");
        model.onGlobalSearch(query.requestId(), new Items.Failed("GitHub's search limit is spent until 16:42"));
        assertTrue(ScreensGoldenTest.frame(model, 60, 16).contains("16:42"));
        model.update(Command.START_FILTER);
        model.update(Command.BACKSPACE);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("is:issue", model.state().search().draft().keyword());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(GlobalSearch.EMPTY, model.state().search());
    }

    @Test
    void ignoresLateResultsAndGrowsAtTheEnd() {
        model.update(Command.NEXT_TAB);
        Effect.GlobalQuery old = submit(model, "is:pr");
        Effect.GlobalQuery query = submit(model, " author:@me");
        model.onGlobalSearch(old.requestId(), new Items.Failed("late"));
        assertInstanceOf(Items.Loading.class, model.state().search().results());
        model.onGlobalSearch(
                query.requestId(), new Items.Ready(List.of(PullFixtures.item(42)), Optional.empty(), true));
        Effect.GlobalQuery next = assertInstanceOf(Effect.GlobalQuery.class, model.update(Command.MOVE_DOWN));
        assertEquals(2, next.page());
        model.onGlobalSearch(next.requestId(), new Items.Ready(List.of(PullFixtures.item(43))));
        assertEquals(2, model.state().search().rows().size());
    }
}
