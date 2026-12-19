package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The keyword filter and the stale toggle, on a dashboard tile and on a repository tab. */
class ListFilteringTest {

    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");

    /** Updated two months before the test clock. */
    private static WorkItem stale(int number) {
        WorkItem pull = WorkNavigationTest.pull(GH_LUNA, number);
        return new WorkItem(
                pull.kind(),
                pull.repo(),
                pull.number(),
                "Old change " + number,
                pull.author(),
                pull.state(),
                pull.draft(),
                pull.branch(),
                pull.labels(),
                Instant.parse("2026-10-12T10:00:00Z"),
                pull.url());
    }

    private static <T extends Effect> T find(Effect effect, Class<T> type) {
        if (effect instanceof Effect.Batch batch) {
            return batch.effects().stream()
                    .filter(type::isInstance)
                    .map(type::cast)
                    .findFirst()
                    .orElseThrow();
        }
        return type.cast(effect);
    }

    private static AppModel dashboard() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = find(model.start(), Effect.LoadDashboard.class).requestId();
        model.onDashboard(
                id,
                Dashboard.Group.MINE,
                new Items.Ready(
                        List.of(WorkNavigationTest.pull(GH_LUNA, 42), WorkNavigationTest.pull(GH_LUNA, 43), stale(9))));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));
        return model;
    }

    private static List<Integer> mine(AppModel model) {
        return model.state().dashboard().rows(Dashboard.Group.MINE).stream()
                .map(WorkItem::number)
                .toList();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    @Test
    void aTileHidesItemsIdleForAMonthUntilHShowsThem() {
        AppModel model = dashboard();
        assertEquals(List.of(42, 43), mine(model));
        assertEquals(1, model.state().dashboard().staleHidden(Dashboard.Group.MINE));

        model.update(Command.TOGGLE_STALE);
        assertEquals(List.of(42, 43, 9), mine(model));

        model.update(Command.TOGGLE_STALE);
        assertEquals(List.of(42, 43), mine(model));
    }

    @Test
    void slashFiltersTheFocusedTileAndEscClearsIt() {
        AppModel model = dashboard();
        model.update(Command.START_FILTER);
        assertTrue(model.state().filtering());

        type(model, "43");
        assertEquals(List.of(43), mine(model));
        assertEquals(
                43, model.state().dashboard().selected().orElseThrow().item().number());

        model.update(Command.BACKSPACE);
        model.update(Command.BACKSPACE);
        assertEquals(List.of(42, 43), mine(model));

        type(model, "zzz");
        assertEquals(List.of(), mine(model));
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().filtering());
        assertEquals(List.of(42, 43), mine(model));
    }

    @Test
    void enterOpensTheMatchAndKeepsTheKeyword() {
        AppModel model = dashboard();
        model.update(Command.START_FILTER);
        type(model, "43");

        model.update(Command.OPEN);

        assertEquals(AppState.Screen.REPOSITORY, model.state().screen());
        assertEquals(43, model.state().open().work().pull().orElseThrow().number());
        Dashboard.Group focus = model.state().dashboard().focus();
        assertEquals("43", model.state().dashboard().filter(focus).keyword());
        assertFalse(model.state().dashboard().typing());
    }

    @Test
    void aRepositoryTabFiltersItsListToo() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(GH_LUNA), false), TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(
                id,
                new Items.Ready(
                        List.of(WorkNavigationTest.pull(GH_LUNA, 42), WorkNavigationTest.pull(GH_LUNA, 43), stale(9))));
        model.update(Command.TAB_PULLS);

        Pane pulls = model.state().open().work().pulls();
        assertEquals(
                List.of(42, 43), pulls.rows().stream().map(WorkItem::number).toList());

        model.update(Command.START_FILTER);
        type(model, "42");
        assertEquals(
                List.of(42),
                model.state().open().work().pulls().rows().stream()
                        .map(WorkItem::number)
                        .toList());

        // Esc clears the filter first, and only then leaves the repository
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AppState.Screen.REPOSITORY, model.state().screen());
        model.update(Command.TOGGLE_STALE);
        assertEquals(3, model.state().open().work().pulls().rows().size());
    }

    @Test
    void movingOnATileEndsTypingSoTheNextKeyActsOnTheFilteredItem() {
        AppModel model = dashboard();
        model.update(Command.START_FILTER);
        type(model, "4");

        model.update(Command.MOVE_DOWN);
        assertFalse(model.state().filtering(), "the keys are commands again");
        model.update(Command.MARK);

        Dashboard.Group focus = model.state().dashboard().focus();
        assertEquals("4", model.state().dashboard().filter(focus).keyword(), "the keyword stays");
        assertEquals(
                List.of(43),
                model.state().dashboard().bulk().marked().stream()
                        .map(WorkItem::number)
                        .toList());

        // Slash types again from the same keyword
        model.update(Command.START_FILTER);
        type(model, "2");
        assertEquals(List.of(42), mine(model));
    }

    @Test
    void movingOnTheRepositoryListEndsTypingSoAKeyActsOnTheFilteredRepository() {
        AppModel model = RepoActionTest.list();
        model.update(Command.START_FILTER);
        type(model, "octocat");
        model.update(Command.MOVE_DOWN);
        RepoRef selected = model.state().picker().selected().orElseThrow().repo();

        assertFalse(model.state().filtering());
        assertEquals("octocat", model.state().picker().filter());

        model.update(Command.APPROVE);

        RepoAction.Bulk archive = assertInstanceOf(RepoAction.Bulk.class, RepoActionTest.popup(model));
        assertEquals(
                List.of(selected),
                archive.targets().stream().map(RepoAction.Target::repo).toList());
        assertEquals(selected, model.state().picker().selected().orElseThrow().repo(), "the cursor stays");
    }

    @Test
    void movingInTheInboxEndsTypingSoSpaceMarksTheFilteredThread() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = find(model.start(), Effect.LoadInbox.class).requestId();
        model.onInbox(id, List.of(InboxTest.REVIEW, InboxTest.MENTION, InboxTest.RELEASE));
        model.update(Command.SHOW_INBOX);
        model.update(Command.START_FILTER);
        type(model, "o");

        model.update(Command.MOVE_DOWN);
        assertFalse(model.state().filtering());
        model.update(Command.MARK);

        assertEquals(
                List.of(model.state().inbox().selected().orElseThrow()),
                model.state().inbox().triage().marked());
        assertEquals("o", model.state().inbox().filter().keyword());
    }

    @Test
    void movingOnARepositoryTabEndsTypingSoSpaceMarksTheFilteredItem() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(GH_LUNA), false), TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(
                id,
                new Items.Ready(List.of(
                        WorkNavigationTest.pull(GH_LUNA, 41),
                        WorkNavigationTest.pull(GH_LUNA, 42),
                        WorkNavigationTest.pull(GH_LUNA, 43))));
        model.update(Command.TAB_PULLS);
        model.update(Command.START_FILTER);
        type(model, "4");

        model.update(Command.END);
        assertFalse(model.state().filtering());
        model.update(Command.MARK);

        assertEquals(
                List.of(43),
                model.state().open().work().bulk().marked().stream()
                        .map(WorkItem::number)
                        .toList());
        assertEquals("4", model.state().open().work().filter().orElseThrow().keyword());
    }
}
