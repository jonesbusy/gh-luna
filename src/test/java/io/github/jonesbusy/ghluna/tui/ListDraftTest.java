package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

/** t on the dashboard and the pull requests tab: drafts become ready for review, the others become drafts. */
class ListDraftTest {

    private static final RepoRef GH_LUNA = PullFixtures.GH_LUNA;

    private static WorkItem draft(int number) {
        return new WorkItem(
                WorkItem.Kind.PULL_REQUEST,
                GH_LUNA,
                number,
                "Work in progress",
                "alice",
                WorkItem.State.OPEN,
                true,
                Optional.of("wip"),
                List.of(),
                Instant.parse("2026-12-01T10:00:00Z"),
                "https://github.com/octocat/gh-luna/pull/" + number);
    }

    /** The pull requests tab lists #42 (ready) and #44 (a draft). */
    private static AppModel pulls() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(GH_LUNA), false), TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42), draft(44))));
        model.onIssues(id, new Items.Ready(List.of()));
        model.update(Command.TAB_PULLS);
        model.update(Command.HOME);
        return model;
    }

    /** The dashboard: #44 (a draft) in the user's pull requests, issue #7 assigned. */
    private static AppModel dashboard() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        Effect start = model.start();
        long id = ((Effect.Batch) start)
                .effects().stream()
                        .filter(Effect.LoadDashboard.class::isInstance)
                        .map(effect -> ((Effect.LoadDashboard) effect).requestId())
                        .findFirst()
                        .orElseThrow();
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(draft(44))));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of(WorkNavigationTest.issue(GH_LUNA, 7))));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboardDone(id, group);
        }
        return model;
    }

    private static Dashboard.Bulk repoBulk(AppModel model) {
        return model.state().open().work().bulk();
    }

    private static WorkItem listed(AppModel model, int number) {
        return model.state().open().work().pulls().rows().stream()
                .filter(item -> item.number() == number)
                .findFirst()
                .orElseThrow();
    }

    @Test
    void tOnAReadyPullRequestProposesADraftAndEnterRunsIt() {
        AppModel model = pulls();
        assertEquals(
                42,
                model.state()
                        .open()
                        .work()
                        .pane()
                        .flatMap(Pane::selected)
                        .orElseThrow()
                        .number());

        model.update(Command.DRAFT);
        Dashboard.Bulk.Proposal proposal = repoBulk(model).proposed().orElseThrow();
        assertEquals(PullOperation.CONVERT_TO_DRAFT, proposal.operation());
        assertEquals(
                List.of(42), proposal.items().stream().map(WorkItem::number).toList());

        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(PullOperation.CONVERT_TO_DRAFT, run.operation());
        model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.CONVERT_TO_DRAFT,
                List.of(new BulkResult.Outcome(GH_LUNA, 42, true, "Converted #42 to a draft"))));

        // The pull request stays on the list, now shown as a draft
        assertTrue(listed(model, 42).draft());
    }

    @Test
    void tOnMarkedDraftsProposesThemReady() {
        AppModel model = pulls();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);

        model.update(Command.DRAFT);

        Dashboard.Bulk.Proposal proposal = repoBulk(model).proposed().orElseThrow();
        assertEquals(PullOperation.MARK_READY, proposal.operation());
        assertEquals(
                List.of(44), proposal.items().stream().map(WorkItem::number).toList());
    }

    @Test
    void draftsAndReadyPullRequestsMarkedTogetherAreRefused() {
        AppModel model = pulls();
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);

        model.update(Command.DRAFT);

        assertTrue(repoBulk(model).proposed().isEmpty());
        assertEquals(
                "Mark drafts only, or ready pull requests only: t turns one into the other",
                repoBulk(model).note().orElseThrow().text());
    }

    @Test
    void tOnTheDashboardMarksTheDraftUnderTheCursorReady() {
        AppModel model = dashboard();

        model.update(Command.DRAFT);

        Dashboard.Bulk.Proposal proposal =
                model.state().dashboard().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.MARK_READY, proposal.operation());
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        Effect after = model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.MARK_READY,
                List.of(new BulkResult.Outcome(GH_LUNA, 44, true, "Marked #44 ready for review"))));

        WorkItem shown = model.state().dashboard().rows(Dashboard.Group.MINE).getFirst();
        assertEquals(44, shown.number());
        assertTrue(!shown.draft());
        // GitHub's search lags behind the change: reading it now would show the draft again
        assertEquals(Effect.NONE, after);
    }

    @Test
    void anIssueCannotBeADraft() {
        AppModel model = dashboard();
        for (int tile = 0;
                tile < Dashboard.Group.values().length
                        && model.state().dashboard().focus() != Dashboard.Group.ASSIGNED;
                tile++) {
            model.update(Command.PAGE_DOWN);
        }
        assertEquals(Dashboard.Group.ASSIGNED, model.state().dashboard().focus());

        model.update(Command.DRAFT);

        assertTrue(model.state().dashboard().bulk().proposed().isEmpty());
        assertEquals(
                "#7 is an issue: only a pull request can be a draft",
                model.state().dashboard().bulk().note().orElseThrow().text());
    }
}
