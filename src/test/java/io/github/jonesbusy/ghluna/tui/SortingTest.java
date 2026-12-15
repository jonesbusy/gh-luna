package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** S sorts the list in view, and the cursor stays on its item. */
class SortingTest {

    private static final Path ROOT = Path.of("/work");
    private static final RepoRef LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef ALPHA = new RepoRef("octocat", "alpha");
    private static final RepoRef ZETA = new RepoRef("octocat", "zeta");
    private static final RepoRef FORK = new RepoRef("octocat", "fork");

    private static final List<WorkItem> ITEMS = List.of(
            ListSortTest.item(LUNA, 5, "beta", "zoe", List.of(), "2026-12-14T00:00:00Z"),
            ListSortTest.item(LUNA, 9, "alpha", "adam", List.of("ui"), "2026-12-13T00:00:00Z"),
            ListSortTest.item(LUNA, 7, "gamma", "bob", List.of(), "2026-12-12T00:00:00Z"));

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

    private static List<Integer> numbers(List<WorkItem> rows) {
        return rows.stream().map(WorkItem::number).toList();
    }

    @Test
    void sCyclesTheFocusedTileAndKeepsTheSelection() {
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = find(model.start(), Effect.LoadDashboard.class).requestId();
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(ITEMS));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of()));
        model.update(Command.MOVE_DOWN);
        Dashboard.Group mine = Dashboard.Group.MINE;

        model.update(Command.SORT);
        assertEquals(ListSort.STALEST, model.state().dashboard().filter(mine).sort());
        assertEquals(List.of(7, 9, 5), numbers(model.state().dashboard().rows(mine)));
        assertEquals(
                9, model.state().dashboard().selected().orElseThrow().item().number());

        model.update(Command.SORT);
        model.update(Command.SORT);
        assertEquals(ListSort.TITLE, model.state().dashboard().filter(mine).sort());
        assertEquals(List.of(9, 5, 7), numbers(model.state().dashboard().rows(mine)));
        assertEquals(
                9, model.state().dashboard().selected().orElseThrow().item().number());

        // The other tiles keep their own order
        assertEquals(
                ListSort.UPDATED,
                model.state().dashboard().filter(Dashboard.Group.REVIEW).sort());
    }

    @Test
    void aRepositoryTabSortsWithoutTheRepositoryOrder() {
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.of(LUNA), false), TestClock.FIXED);
        model.start();
        model.onPulls(model.state().open().requestId(), new Items.Ready(ITEMS));
        model.update(Command.TAB_PULLS);

        for (int press = 0; press < ListSort.values().length - 1; press++) {
            model.update(Command.SORT);
        }
        // Six orders, not seven: the repository order is skipped, so the cycle is back at the start
        assertEquals(
                ListSort.UPDATED, model.state().open().work().pulls().filter().sort());
        // Sorting survives a refresh
        model.update(Command.SORT);
        model.onPulls(model.state().open().requestId(), new Items.Ready(ITEMS));
        assertEquals(
                ListSort.STALEST, model.state().open().work().pulls().filter().sort());
    }

    @Test
    void thePickerSortsInsideEachGroupByLastPush() {
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        long id = ((Effect.Load) model.start()).requestId();
        model.onLocals(
                id,
                List.of(new LocalClone(
                        LUNA,
                        ROOT.resolve("gh-luna"),
                        new Match(new Remote("origin", "git@github.com:octocat/gh-luna.git"), LUNA))));
        model.onRemote(
                id,
                new RepoListing.Listed(
                        "octocat",
                        "GH_TOKEN",
                        List.of(LUNA, ALPHA, ZETA, FORK),
                        Map.of(FORK, new RepoFlags(true, false)),
                        Map.of(
                                ALPHA, Instant.parse("2026-01-01T00:00:00Z"),
                                ZETA, Instant.parse("2026-12-01T00:00:00Z"))));
        assertEquals(List.of(LUNA, ALPHA, FORK, ZETA), repos(model));

        model.update(Command.SORT);
        assertEquals(RepoSort.PUSHED, model.state().picker().sort());
        // The clone stays in its group on top; never pushed goes last
        assertEquals(List.of(LUNA, ZETA, ALPHA, FORK), repos(model));

        model.update(Command.START_FILTER);
        "is:fork".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertEquals(List.of(FORK), repos(model));
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.START_FILTER);
        "-is:fork -is:cloned".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertEquals(List.of(ZETA, ALPHA), repos(model));
    }

    private static List<RepoRef> repos(AppModel model) {
        return model.state().picker().rows().stream()
                .filter(PickerState.Row.Item.class::isInstance)
                .map(row -> ((PickerState.Row.Item) row).entry().repo())
                .toList();
    }
}
